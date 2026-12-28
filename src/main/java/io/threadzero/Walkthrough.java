package io.threadzero;

import java.util.UUID;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Only activated by the explicit offline demonstration switch. */
@Component
@Profile("walkthrough")
public class Walkthrough implements CommandLineRunner {
    private final Workflow workflow;
    public Walkthrough(Workflow workflow){this.workflow=workflow;}
    @org.springframework.beans.factory.annotation.Value("${spring.datasource.url}")
    private String url;
    @Override public void run(String... args){
        if(!url.equals("jdbc:h2:mem:walkthrough;MODE=PostgreSQL"))
            throw new IllegalStateException("Walkthrough requires the isolated demo database");
        var request=new Workflow.Request(UUID.randomUUID().toString(),"service,status\napi,ok\nworker,timeout\napi,ok");
        var job=workflow.submit("author",request);
        System.out.println(job.status()+"\n"+job.report());
        var reviewed=workflow.change("reviewer",job.id(),"review",job.version());
        System.out.println(reviewed.status()+" · "+reviewed.review());
        var approved=workflow.change("author",job.id(),"approve",reviewed.version());
        System.out.println(approved.status()+" · "+approved.operationId());
        if(workflow.dispatch("author")!=1 || workflow.dispatch("author")!=0
                || !workflow.submit("author",request).status().equals("PUBLISHED")
                || workflow.publications("reader").size()!=1)throw new IllegalStateException("Publication mismatch");
        System.out.println("PUBLISHED · 1 report · replay added 0");
    }
}
