package cn.campus.exam;

import org.apache.ibatis.annotations.*;
import java.util.*;
import static cn.campus.exam.Models.*;

@Mapper
public interface Store {
    @Select("select * from people where username=#{username}") User user(String username);
    @Select("select username,name,clazz,role from people order by role,clazz,username") List<User> users();
    @Select("select distinct clazz from people where role='STUDENT' order by clazz") List<String> classes();
    @Select("select count(*) from people") int userCount();
    @Insert("insert into people(username,name,clazz,role,password_hash) values (#{username},#{name},#{clazz},#{role},#{passwordHash})")
    void addUser(User user);
    @Update("update people set password_hash=#{hash} where username=#{username}")
    void changePassword(String username,String hash);
    @Select("select id,name,rules_json,materials is not null has_materials from banks order by id") List<Bank> banks();
    @Select("select id,name,rules_json,materials is not null has_materials from banks where id=#{id}") Bank bank(long id);
    @Select("select id,materials from banks where id=#{id}") Bank materials(long id);
    @Insert("insert into banks(name,rules_json,materials) values (#{name},#{rulesJson},#{materials})")
    @Options(useGeneratedKeys=true,keyProperty="id") void addBank(Bank bank);

    @Insert("""
        insert into exams(title,clazz,bank_id,bank_name,minutes,total,notice,start_at,created_at,rules_json,practice_id)
        values(#{title},#{clazz},#{bankId},#{bankName},#{minutes},#{total},#{notice},#{startAt},#{createdAt},#{rulesJson},#{practiceId})
        """)
    @Options(useGeneratedKeys=true,keyProperty="id") void addExam(Exam exam);
    @Insert("insert into roster(exam_id,username,name,clazz) select #{examId},username,name,clazz from people where clazz=#{clazz} and role='STUDENT'")
    int snapshot(long examId,String clazz);
    @Update("""
        update roster set seen_at=#{now} where username=#{username} and seen_at is null
        and exam_id in (select id from exams where closed=false)
        """)
    int markSeen(String username,long now);
    @Select("select username,name,clazz,seen_at,'STUDENT' role from roster where exam_id=#{examId} order by username")
    List<User> roster(long examId);
    @Select("select count(*) from roster where exam_id=#{id} and username=#{username}")
    int enrolled(long id,String username);
    @Select("select * from exams where id=#{id}") Exam exam(long id);
    @Update("update exams set closed=true where id=#{id}") int close(long id);
    @Select("""
        select e.*, (select count(*) from roster r where r.exam_id=e.id) as count,
        (select count(*) from attempts a where a.exam_id=e.id and a.submitted_at is not null) submitted,
        (select count(*) from attempts a where a.exam_id=e.id and a.submitted_at is null and a.deadline>#{now}) active,
        (select coalesce(round(avg(a.score),1),0) from attempts a where a.exam_id=e.id) average
        from exams e where e.practice_id is null and (#{student} is null or exists(
          select 1 from roster r where r.exam_id=e.id and r.username=#{student}))
        order by e.id desc
        """)
    List<Exam> exams(@Param("student") String student,@Param("now") long now);
    @Select("select username from people where username=#{username} for update") String lockUser(String username);
    @Select("select id,exam_id,username,started_at,deadline,submitted_at,score,auto,token,client_mode from attempts where exam_id=#{examId} and username=#{username}")
    Attempt attemptOf(long examId,String username);
    @Select("select id,exam_id,username,started_at,deadline,submitted_at,score,auto,items_json,client_mode from attempts where exam_id=#{examId}")
    List<Attempt> attempts(long examId);
    @Select("select id,exam_id,username,started_at,deadline,submitted_at,score,auto,token,items_json,logs,client_mode from attempts where id=#{id}")
    Attempt attempt(long id);
    @Select("select id,answer from attempts where id=#{id}") Attempt answer(long id);
    @Insert("insert into attempts(exam_id,username,started_at,deadline,token,client_mode) values(#{examId},#{username},#{startedAt},#{deadline},#{token},#{clientMode})")
    @Options(useGeneratedKeys=true,keyProperty="id") void begin(Attempt attempt);
    @Update("""
        update attempts set submitted_at=#{submittedAt},score=#{score},auto=#{auto},items_json=#{itemsJson},logs=#{logs},answer=#{answer}
        where id=#{id} and submitted_at is null
        """)
    int finish(Attempt a);
    @Insert("""
        insert into practices(title,clazz,bank_id,minutes,total,notice,created_at,seed)
        values(#{title},#{clazz},#{bankId},#{minutes},#{total},#{notice},#{createdAt},#{seed})
        """)
    @Options(useGeneratedKeys=true,keyProperty="id") void publishPractice(Practice practice);
    @Select("select count(*) from practices where seed=#{seed}") int seeded(String seed);
    @Select("""
        select p.*,b.name bank_name,b.rules_json from practices p join banks b on b.id=p.bank_id
        where #{clazz} is null or p.clazz in ('*',#{clazz}) order by p.id desc
        """)
    List<Practice> practices(@Param("clazz") String clazz);
    @Select("select * from practices where id=#{id} for update") Practice practice(long id);
    @Update("update practices set closed=#{closed} where id=#{id}") int visibility(long id,boolean closed);
    @Insert("insert into roster(exam_id,username,name,clazz,seen_at) values(#{exam},#{u.username},#{u.name},#{u.clazz},#{now})")
    void enrollOne(long exam,User u,long now);
    @Select("""
        select e.id from exams e join roster r on r.exam_id=e.id left join attempts a on e.id=a.exam_id
        where e.practice_id=#{id} and r.username=#{user} and a.submitted_at is null
        order by e.id desc limit 1
        """)
    Long unfinished(long id,String user);
    @Select("""
        select a.id,a.exam_id,a.started_at,a.deadline,a.submitted_at,a.score,a.auto,a.client_mode
        from attempts a join exams e on e.id=a.exam_id where e.practice_id=#{id} and a.username=#{user}
        order by a.id desc
        """)
    List<Attempt> practiceHistory(long id,String user);
    @Update("backup to #{file}") void backup(String file);
}
