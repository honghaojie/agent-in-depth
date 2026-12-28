package io.threadzero;

import io.threadzero.registry.AgentRegistry;
import io.threadzero.runtime.ReportAgent;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;

/** One durable workflow. Only the report, never the input, can cross into shared. */
@Service
public class Workflow {
    public record Task(String id, String workspace, String status, String report, String review,
                       int version, String operationId) {}
    public record Event(String taskId, String kind, String at, String detail) {}
    public record Publication(String taskId, String report) {}
    public record Request(String requestId, String csv) {}
    public record Change(int version) {}
    private record Stored(Task task, String csv) {}
    private static final String SELECT = """
        select j.*,o.operation_id from job j left join outbox o on j.id=o.job_id
        """;
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final ReportAgent agent;
    private final AgentRegistry registry;
    private final Publisher publisher;

    public Workflow(JdbcTemplate db, TransactionTemplate tx, ReportAgent agent,
                    AgentRegistry registry, Publisher publisher) {
        this.db=db; this.tx=tx; this.agent=agent; this.registry=registry; this.publisher=publisher;
    }

    static void allow(String actor,String... roles) {
        if(actor==null || !List.of(roles).contains(actor)) throw new Denied();
    }
    static class Denied extends RuntimeException {}
    static class Conflict extends RuntimeException {}
    private static Task task(java.sql.ResultSet rs, String actor) throws java.sql.SQLException {
        return new Task(rs.getString("id"),actor.equals("reviewer")?"review":"lab",
                rs.getString("status"),rs.getString("report"),rs.getString("review"),
                rs.getInt("revision"),rs.getString("operation_id"));
    }
    private void log(String id,String kind,String detail){
        db.update("insert into audit_event(job_id,kind,detail) values(?,?,?)",id,kind,detail);
    }
    private Optional<Task> original(Request input){
        return db.query(SELECT+" where owner_id='author' and workspace='lab' and request_id=?",
                (rs,n)->new Stored(task(rs,"author"),rs.getString("csv_data")), input.requestId())
            .stream().findFirst().map(row->{
                if(!row.csv().equals(input.csv())) throw new Conflict();
                return row.task();
            });
    }
    private Task load(String id,String actor){
        return db.query(SELECT+" where j.id=?",(rs,n)->task(rs,actor),id)
                .stream().findFirst().orElseThrow(Conflict::new);
    }
    public Task submit(String actor, Request input){
        allow(actor,"author");
        if(input==null || input.requestId()==null || !input.requestId().matches("[a-zA-Z0-9_-]{1,80}")
                || input.csv()==null || input.csv().length()>32768) throw new IllegalArgumentException();
        var previous=original(input);
        if(previous.isPresent()) return previous.get();
        var worker=registry.resolve("lab","report");
        // Model calls may block. Keep them outside the database transaction.
        var result=agent.run(input.csv());
        String id=UUID.randomUUID().toString();
        try {
            return tx.execute(s->{
                db.update("""
                    insert into job(id,owner_id,workspace,request_id,csv_data,report,review,status,revision)
                    values(?,'author','lab',?,?,?,'','WAITING_REVIEW',1)
                    """,id,input.requestId(),input.csv(),result.report());
                db.update("insert into review_inbox(job_id,destination) values(?,'review')",id);
                log(id,"CREATED",worker.id()+" · "+String.join(" → ",result.trace()));
                log(id,"ROUTED","lab → review");
                return load(id,actor);
            });
        } catch(DuplicateKeyException race){
            // A concurrent submission may have won. Read only after the losing transaction rolls back.
            return original(input).orElseThrow(()->race);
        }
    }
    public Map<String,Object> assignment(String actor,String id){
        allow(actor,"reviewer");
        return db.query("""
            select j.id,j.revision,j.csv_data,j.report from job j join review_inbox i on j.id=i.job_id
            where j.id=? and i.destination='review' and i.consumed=false and j.status='WAITING_REVIEW'
            """,(r,n)->Map.<String,Object>of("id",r.getString(1),"version",r.getInt(2),
                "csv",r.getString(3),"report",r.getString(4)),id).stream().findFirst().orElseThrow(Conflict::new);
    }
    public Task change(String actor,String id,String action,int version){
        return change(actor,id,action,version,null);
    }
    public Task change(String actor,String id,String action,int version,Boolean externalCheck){
        if(action.equals("review")) allow(actor,"reviewer"); else allow(actor,"author");
        if(version<1) throw new IllegalArgumentException();
        return tx.execute(s->{
            var old=load(id,actor);
            if(old.version()!=version) throw new Conflict();
            String next;
            String note=old.review();
            String detail=actor;
            switch(action){
                case "review" -> {
                    if(!old.status().equals("WAITING_REVIEW")) throw new Conflict();
                    var verifier=registry.resolve("review","recount");
                    if(db.update("update review_inbox set consumed=true where job_id=? and destination='review' and consumed=false",id)!=1)
                        throw new Conflict();
                    var csv=db.queryForObject("select csv_data from job where id=?",String.class,id);
                    boolean matches=agent.verify(csv,old.report()) && !Boolean.FALSE.equals(externalCheck);
                    note=matches?"按原始行独立复算，统计一致":"复算不一致，禁止发布";
                    if(externalCheck!=null) note="跨进程复核 · "+note;
                    next=matches?"WAITING_APPROVAL":"REJECTED";
                    detail=verifier.id()+" · "+note;
                }
                case "approve", "reject" -> {
                    if(!old.status().equals("WAITING_APPROVAL")) throw new Conflict();
                    next=action.equals("approve")?"APPROVED":"REJECTED";
                }
                case "cancel" -> {
                    if(!Set.of("WAITING_REVIEW","WAITING_APPROVAL").contains(old.status())) throw new Conflict();
                    next="CANCELLED";
                }
                default -> throw new IllegalArgumentException();
            }
            int changed=db.update("update job set status=?,review=?,revision=revision+1 where id=? and status=? and revision=?",
                    next,note,id,old.status(),version);
            if(changed!=1) throw new Conflict();
            if(next.equals("CANCELLED")) db.update("update review_inbox set consumed=true where job_id=?",id);
            if(next.equals("APPROVED")){
                String operation=UUID.randomUUID().toString();
                db.update("insert into outbox(operation_id,job_id,approved_revision,snapshot) values(?,?,?,?)",
                        operation,id,version+1,old.report());
                detail+=" · "+operation;
            }
            log(id,next,detail);
            return load(id,actor);
        });
    }
    public Map<String,Object> state(String actor){
        allow(actor,"author","reviewer","reader");
        if(actor.equals("reader")) return Map.of("actor",actor,"tasks",List.of(),"events",List.of(),"agents",List.of());
        String scope=actor.equals("author")?"j.owner_id='author' and j.workspace='lab'":
                "exists(select 1 from review_inbox i where i.job_id=j.id and i.destination='review')";
        var tasks=db.query(SELECT+" where "+scope+" order by j.created_at desc,j.id limit 100",(rs,n)->task(rs,actor));
        var events=db.query("select e.* from audit_event e join job j on j.id=e.job_id where "+scope+" order by seq desc limit 300",
                (r,n)->new Event(r.getString("job_id"),r.getString("kind"),r.getTimestamp("happened_at").toInstant().toString(),r.getString("detail")));
        return Map.of("actor",actor,"tasks",tasks,"events",events,"agents",registry.list());
    }
    public List<Publication> publications(String actor){
        allow(actor,"author","reviewer","reader");
        return db.query("select job_id,report from publication order by published_at desc limit 100",
                (r,n)->new Publication(r.getString(1),r.getString(2)));
    }
    public int dispatch(String actor){
        allow(actor,"author");
        int delivered=0;
        for(String op:db.queryForList("select operation_id from outbox where delivered=false order by operation_id limit 100",String.class)){
            publisher.accept(op);
            if(publisher.acknowledge(op)) delivered++;
        }
        return delivered;
    }
}
