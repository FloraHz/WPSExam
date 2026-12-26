package cn.campus.exam;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.*;
import java.nio.file.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static cn.campus.exam.Models.*;
import static cn.campus.exam.Failure.*;

@RestController
@RequestMapping("/api")
public class ExamController {
    private final ExamService service;
    private final Store store;
    private final BankFiles importer;
    private final LiveHub hub;
    public ExamController(ExamService service,Store store,BankFiles importer,LiveHub hub){
        this.hub=hub;
        this.service=service;this.store=store;this.importer=importer;
    }
    @PostMapping("/banks/import") BankFiles.Preview importBank(@RequestAttribute User me,@RequestParam MultipartFile file,
          @RequestParam(defaultValue="false") boolean save,@RequestParam(required=false) String name) throws Exception{
        allowed(!me.isStudent());return importer.read(file,save,name);
    }
    @GetMapping("/banks/template") ResponseEntity<byte[]> template(@RequestAttribute User me)throws Exception {
        allowed(!me.isStudent());return file(ExcelQuestions.template(),"选择题导入模板.xlsx");
    }
    @PostMapping("/banks/{id}/trial") List<Grader.Item> trial(@RequestAttribute User me,@PathVariable long id,
            @RequestParam(required=false) MultipartFile file,@RequestParam(defaultValue="{}") String answers)throws Exception{
        allowed(!me.isStudent());return service.preview(id,file,answers);
    }
    @GetMapping("/banks/{id}/materials") ResponseEntity<byte[]> trialFiles(@RequestAttribute User me,@PathVariable long id){
        allowed(!me.isStudent());
        byte[] bytes=found(store.materials(id)).materials;
        return file(bytes==null?Grader.materials():bytes,"题库素材-"+id+".zip");
    }
    @GetMapping("/banks/{id}/export") ResponseEntity<byte[]> exportBank(@RequestAttribute User me,@PathVariable long id)throws Exception {
        allowed(!me.isStudent());return file(importer.export(id),"题库-"+id+".zip");
    }

    private ResponseEntity<byte[]> file(byte[] data,String name){
        String type=name.endsWith(".xlsx")?"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet":"application/zip";
        String encoded=URLEncoder.encode(name,StandardCharsets.UTF_8).replace("+","%20");
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(type))
            .header("Content-Disposition","attachment; filename*=UTF-8''"+encoded).body(data);
    }
    @GetMapping("/banks") List<Bank> banks(@RequestAttribute User me){
        allowed(!me.isStudent());return service.banks();
    }
    @GetMapping("/types") Map<String,String> types(@RequestAttribute User me){
        allowed(!me.isStudent());return Grader.types();
    }
    @PostMapping("/banks") Bank add(@RequestAttribute User me,@RequestParam String name,@RequestParam String rules,
                                     @RequestParam(required=false) MultipartFile file,@RequestParam(required=false) Long sourceId) throws Exception{
        allowed(!me.isStudent());
        byte[] asset=file!=null&&!file.isEmpty()?file.getBytes():sourceId==null?null:found(store.materials(sourceId)).materials;
        return service.addBank(name,service.rules(rules),asset);
    }
    @GetMapping("/practices") List<Practice> practices(@RequestAttribute User me){return service.practices(me);}
    @PostMapping("/practices") Practice publishPractice(@RequestBody Publish form,@RequestAttribute User me){
        allowed(!me.isStudent());var p=service.publishPractice(form,null);hub.changed("PRACTICE",p.clazz);return p;
    }
    @PostMapping("/practices/{id}/open") Exam open(@PathVariable long id,@RequestAttribute User me){
        return service.openPractice(id,me);
    }
    @PostMapping("/practices/{id}/visibility") Map<String,Boolean> visibility(@PathVariable long id,
            @RequestBody Map<String,Boolean> input,@RequestAttribute User me){
        allowed(!me.isStudent());Boolean closed=input.get("closed");check(closed!=null,"缺少上下架状态");
        check(store.visibility(id,closed)==1,"找不到练习");hub.changed("PRACTICE",store.practice(id).clazz);return Map.of("closed",closed);
    }
    @GetMapping("/exams") List<Exam> exams(@RequestAttribute User me){return service.exams(me);}
    @PostMapping("/exams") Exam publish(@RequestAttribute User me,@RequestBody Publish form){
        allowed(!me.isStudent());var e=service.publish(form);hub.changed("EXAM",e.clazz);return e;
    }
    @GetMapping("/exams/{id}") Exam exam(@PathVariable long id,@RequestAttribute User me){return service.detail(id,me);}
    @PostMapping("/exams/{id}/close") Exam close(@PathVariable long id,@RequestAttribute User me){
        allowed(!me.isStudent());store.close(id);var e=service.detail(id,me);hub.changed("EXAM",e.clazz);return e;
    }
    @PostMapping("/exams/{id}/start") Start start(@PathVariable long id,@RequestAttribute User me,
                                                  @RequestParam(defaultValue="WEB") String client){
        var started=service.start(id,me,client);hub.staff();return started;
    }
    @GetMapping("/exams/{id}/materials") ResponseEntity<byte[]> materials(@PathVariable long id,@RequestAttribute User me){
        var exam=service.detail(id,me);
        check(!me.isStudent()||exam.now>=exam.startAt,"未到开考时间");
        byte[] zip=found(store.materials(exam.bankId)).materials;
        return file(zip==null?Grader.materials():zip,"考试素材-"+id+".zip");
    }
    @PostMapping("/attempts/{id}/submit") Result submit(@PathVariable long id,
        @RequestAttribute(required=false) User me,@RequestHeader(value="X-Submit-Token",required=false) String token,
        @RequestParam(required=false) MultipartFile file,@RequestParam(defaultValue="") String logs,
        @RequestParam(defaultValue="false") boolean auto,@RequestParam(defaultValue="{}") String answers) throws Exception {
        var result=service.submit(id,me,token,file,logs,auto,answers);hub.staff();return result;
    }
    @GetMapping("/attempts/{id}") Result result(@PathVariable long id,@RequestAttribute User me){
        return service.result(id,me);
    }
    @GetMapping("/attempts/{id}/file") ResponseEntity<byte[]> original(@PathVariable long id,@RequestAttribute User me){
        allowed(!me.isStudent());var data=found(store.answer(id)).answer;check(data!=null && data.length>0,"未上传答卷");
        return file(data,"原始答卷-"+id+".zip");
    }
    @GetMapping("/exams/{id}/monitor") Monitor monitor(@PathVariable long id,@RequestAttribute User me){
        allowed(!me.isStudent());return service.monitor(id);
    }
    @GetMapping("/exams/{id}/export") ResponseEntity<byte[]> export(@PathVariable long id,@RequestAttribute User me) throws Exception{
        allowed(!me.isStudent());
        return file(Spreadsheets.report(service.monitor(id),service),"班级成绩与扣分明细-"+id+".xlsx");
    }
    @GetMapping("/backup") ResponseEntity<byte[]> backup(@RequestAttribute User me) throws Exception{
        allowed(me.isAdmin());
        Path path=Files.createTempFile("campus-", ".zip");
        try{
            store.backup(path.toString());
            return file(Files.readAllBytes(path),"机房数据库-"+System.currentTimeMillis()+".zip");
        }finally{Files.deleteIfExists(path);}
    }
}
