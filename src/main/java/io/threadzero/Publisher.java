package io.threadzero;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Independent receiver and sender commits make loss of the acknowledgement reproducible. */
@Service
public class Publisher {
    private final JdbcTemplate db;
    public Publisher(JdbcTemplate db){this.db=db;}
    private record Envelope(String task,int version,String report,boolean delivered){}
    private Envelope lock(String op){
        var e=db.queryForObject("select * from outbox where operation_id=? for update",
                (r,n)->new Envelope(r.getString("job_id"),r.getInt("approved_revision"),r.getString("snapshot"),r.getBoolean("delivered")),op);
        if(e==null) throw new Workflow.Conflict();
        if(!e.delivered() && db.queryForObject("select count(*) from job where id=? and status='APPROVED' and revision=? and report=?",
                Integer.class,e.task(),e.version(),e.report())!=1) throw new Workflow.Conflict();
        return e;
    }
    @Transactional
    public void accept(String op){
        var e=lock(op);
        if(e.delivered()) return;
        var prior=db.queryForList("select report from publication where operation_id=? and job_id=?",String.class,op,e.task());
        if(prior.isEmpty()){
            db.update("insert into publication(operation_id,job_id,report) values(?,?,?)",op,e.task(),e.report());
            db.update("insert into audit_event(job_id,kind,detail) values(?,'ACCEPTED',?)",e.task(),op);
        }else if(!prior.getFirst().equals(e.report()))throw new Workflow.Conflict();
    }
    @Transactional
    public boolean acknowledge(String op){
        var e=lock(op);
        if(e.delivered())return false;
        if(db.queryForObject("select count(*) from publication where operation_id=? and job_id=? and report=?",
                Integer.class,op,e.task(),e.report())!=1)throw new Workflow.Conflict();
        if(db.update("update job set status='PUBLISHED',revision=revision+1 where id=? and revision=? and status='APPROVED'",
                e.task(),e.version())!=1)throw new Workflow.Conflict();
        db.update("update outbox set delivered=true where operation_id=?",op);
        db.update("insert into audit_event(job_id,kind,detail) values(?,'PUBLISHED',?)",e.task(),op);
        return true;
    }
}
