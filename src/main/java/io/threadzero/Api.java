package io.threadzero;

import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import java.util.*;

/** Explicit role switch for a local, single-operator learning environment only. */
@RestController
@RequestMapping("/api")
public class Api {
    private final Workflow workflow;
    public Api(Workflow workflow){this.workflow=workflow;}
    @GetMapping("/state")
    Object state(@RequestHeader("X-Demo-Actor") String actor){return workflow.state(actor);}
    @GetMapping("/publications")
    Object publications(@RequestHeader("X-Demo-Actor") String actor){return workflow.publications(actor);}
    @PostMapping("/tasks")
    Object submit(@RequestHeader("X-Demo-Actor") String actor,@RequestBody Workflow.Request req){
        return workflow.submit(actor,req);
    }
    @PostMapping("/tasks/{id}/{action}")
    Object change(@RequestHeader("X-Demo-Actor") String actor,@PathVariable String id,@PathVariable String action,
                  @RequestBody Workflow.Change change){return workflow.change(actor,id,action,change.version());}
    record Verdict(int version, Boolean matches) {}
    @GetMapping("/assignments/{id}")
    Object assignment(@RequestHeader("X-Demo-Actor") String actor,@PathVariable String id){return workflow.assignment(actor,id);}
    @PostMapping("/assignments/{id}")
    Object verdict(@RequestHeader("X-Demo-Actor") String actor,@PathVariable String id,@RequestBody Verdict verdict){
        if(verdict.matches()==null) throw new IllegalArgumentException();
        return workflow.change(actor,id,"review",verdict.version(),verdict.matches());
    }
    @PostMapping("/dispatch")
    Object dispatch(@RequestHeader("X-Demo-Actor") String actor){return Map.of("delivered",workflow.dispatch(actor));}
    @ExceptionHandler(Workflow.Denied.class)
    ResponseEntity<?> denied(){return error(403,"当前演示角色没有该操作权限");}
    @ExceptionHandler(Workflow.Conflict.class)
    ResponseEntity<?> conflict(){return error(409,"请求号、任务状态或快照版本冲突，请刷新核对");}
    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<?> invalid(){return error(400,"请核对请求编号、输入数据及操作参数");}
    @ExceptionHandler(IllegalStateException.class)
    ResponseEntity<?> unavailable(){return error(503,"当前执行能力不可用或模型没有完成任务");}
    private ResponseEntity<?> error(int code,String message){return ResponseEntity.status(code).body(Map.of("message",message));}
}
