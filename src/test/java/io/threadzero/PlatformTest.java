package io.threadzero;

import java.util.*;
import java.util.concurrent.*;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:tests;MODE=PostgreSQL;DB_CLOSE_DELAY=-1", "report.ollama.enabled=false"})
@AutoConfigureMockMvc
class PlatformTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    static final String SAMPLE="service,status\napi,ok\nworker,timeout\napi,ok";
    @BeforeEach void reset(){
        for(String table:List.of("audit_event","publication","outbox","review_inbox","job")) db.update("delete from "+table);
    }
    JsonNode call(String actor,String path,Object body,int expected) throws Exception {
        var req = body==null?get("/api/"+path):post("/api/"+path).contentType("application/json").content(json.writeValueAsBytes(body));
        var response=mvc.perform(req.header("X-Demo-Actor",actor)).andReturn().getResponse();
        assertEquals(expected,response.getStatus(),path);
        return json.readTree(response.getContentAsByteArray());
    }
    JsonNode create(String key) throws Exception {return call("author","tasks",Map.of("requestId",key,"csv",SAMPLE),200);}
    JsonNode change(String actor,JsonNode task,String action,int status) throws Exception {
        return call(actor,"tasks/"+task.get("id").asText()+"/"+action,Map.of("version",task.get("version").asInt()),status);
    }
    @Test void realRoundTripAndIsolation() throws Exception {
        var task=create("case-a");
        assertEquals(task,create("case-a"));
        assertEquals(1,db.queryForObject("select count(*) from review_inbox",Integer.class));
        call("author","tasks",Map.of("requestId","case-a","csv",SAMPLE+"\napi,ok"),409);
        assertTrue(call("reader","state",null,200).get("tasks").isEmpty());
        assertTrue(call("reader","state",null,200).get("events").isEmpty());
        change("author",task,"approve",409);
        change("author",task,"review",403);
        var reviewed=change("reviewer",task,"review",200);
        change("author",task,"approve",409);
        change("reviewer",reviewed,"approve",403);
        var approved=change("author",reviewed,"approve",200);
        assertEquals("APPROVED",approved.get("status").asText());
        assertEquals(0,call("reader","publications",null,200).size());
        call("reader","dispatch",Map.of(),403);
        call("author","dispatch",Map.of(),200);
        call("author","dispatch",Map.of(),200);
        var publicItems=call("reader","publications",null,200);
        assertEquals(1,publicItems.size());
        assertEquals(task.get("report"),publicItems.get(0).get("report"));
        assertFalse(publicItems.toString().contains("service,status"));
        assertEquals("PUBLISHED",create("case-a").get("status").asText());
        assertNotEquals(task.get("id"),create("case-b").get("id"));
    }
    @Test void rejectedAndCancelledAreTerminal() throws Exception {
        var a=change("author",change("reviewer",create("reject"),"review",200),"reject",200);
        change("author",a,"approve",409);
        var b=change("author",create("cancel"),"cancel",200);
        change("reviewer",b,"review",409);
        call("author","dispatch",Map.of(),200);
        assertTrue(call("reader","publications",null,200).isEmpty());
        call("reader","tasks",Map.of("requestId","fake","csv",SAMPLE),403);
        call("nobody","state",null,403);
        call("author","tasks",Map.of("requestId","bad","csv","invalid"),400);
    }
    @Test void reviewerClaimsOnlyPendingVersion() throws Exception {
        var task=create("worker");
        String path="assignments/"+task.get("id").asText();
        call("reader",path,null,403);
        assertEquals(SAMPLE,call("reviewer",path,null,200).get("csv").asText());
        call("reviewer",path,Map.of("version",2,"matches",true),409);
        assertEquals("WAITING_APPROVAL",call("reviewer",path,Map.of("version",1,"matches",true),200).get("status").asText());
        call("reviewer",path,null,409);
        call("reviewer",path,Map.of("version",1,"matches",true),409);
        var other=create("negative");
        var denied=call("reviewer","assignments/"+other.get("id").asText(),Map.of("version",1,"matches",false),200);
        assertEquals("REJECTED",denied.get("status").asText());
    }
    @Test void concurrentApprovalsHaveOneWinner() throws Exception {
        var job=change("reviewer",create("race"),"review",200);
        var barrier=new CyclicBarrier(2);
        Callable<Integer> approve=()->{
            barrier.await(5,TimeUnit.SECONDS);
            return mvc.perform(post("/api/tasks/"+job.get("id").asText()+"/approve").header("X-Demo-Actor","author")
                .contentType("application/json").content("{\"version\":"+job.get("version")+"}")).andReturn().getResponse().getStatus();
        };
        try(var pool=Executors.newFixedThreadPool(2)){
            var first=pool.submit(approve);var second=pool.submit(approve);
            assertEquals(Set.of(200,409),Set.of(first.get(10,TimeUnit.SECONDS),second.get(10,TimeUnit.SECONDS)));
        }
        assertEquals(1,db.queryForObject("select count(*) from outbox",Integer.class));
    }
}
