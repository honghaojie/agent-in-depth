package io.threadzero;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryTest {
    @TempDir Path dir;
    ConfigurableApplicationContext open(){
        return new SpringApplicationBuilder(Platform.class).web(WebApplicationType.NONE)
            .run("--spring.datasource.url=jdbc:h2:file:"+dir.resolve("replay")+";MODE=PostgreSQL",
                "--spring.datasource.username=sa","--report.ollama.enabled=false","--logging.level.root=WARN");
    }
    @Test void crashBetweenReceiverCommitAndSenderAck(){
        var request=new Workflow.Request("retry-9",PlatformTest.SAMPLE);
        String id;
        try(var ctx=open()){
            var w=ctx.getBean(Workflow.class);
            var task=w.submit("author",request);
            id=task.id();
            var reviewed=w.change("reviewer",id,"review",1);
            var approved=w.change("author",id,"approve",reviewed.version());
            var p=ctx.getBean(Publisher.class);
            assertThrows(Workflow.Conflict.class,()->p.acknowledge(approved.operationId()));
            p.accept(approved.operationId());
            assertEquals(1,w.publications("reader").size());
            assertEquals("APPROVED",w.submit("author",request).status());
        }
        try(var ctx=open()){
            var w=ctx.getBean(Workflow.class);
            assertEquals(1,w.dispatch("author"));
            assertEquals(0,w.dispatch("author"));
            assertEquals(id,w.publications("reader").getFirst().taskId());
            assertEquals(1,w.publications("reader").size());
            assertEquals("PUBLISHED",w.submit("author",request).status());
            assertEquals(1,ctx.getBean(JdbcTemplate.class).queryForObject("select count(*) from audit_event where kind='ACCEPTED'",Integer.class));
        }
    }
    @Test void snapshotMismatchBlocksDelivery(){
        try(var ctx=open()){
            var w=ctx.getBean(Workflow.class);
            var t=w.submit("author",new Workflow.Request("drift",PlatformTest.SAMPLE));
            w.change("reviewer",t.id(),"review",1);
            w.change("author",t.id(),"approve",2);
            ctx.getBean(JdbcTemplate.class).update("update job set report='changed' where id=?",t.id());
            assertThrows(Workflow.Conflict.class,()->w.dispatch("author"));
            assertTrue(w.publications("reader").isEmpty());
        }
    }
}
