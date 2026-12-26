package cn.campus.exam;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.*;
import static cn.campus.exam.Grader.*;

public final class Models {
    private Models() {}
    public static class User {
        public String username, name, clazz, role;
        public Long seenAt;
        public boolean online;
        @JsonIgnore public String passwordHash;
        @JsonIgnore public boolean isStudent(){return "STUDENT".equals(role);}
        @JsonIgnore public boolean isAdmin(){return "ADMIN".equals(role);}
    }
    public static class Bank {
        public long id;
        public String name;
        public boolean hasMaterials;
        public List<Rule> rules;
        @JsonIgnore public String rulesJson;
        @JsonIgnore public byte[] materials;
    }
    public static class Exam {
        public long id, bankId, startAt, createdAt;
        public Long practiceId;
        public String title, clazz, bankName, notice;
        public boolean closed;
        public int minutes, total, count, submitted, active;
        public double average;
        public Set<String> modules;
        public Attempt myAttempt;
        public List<Rule> rules;
        public long now;
        @JsonIgnore public String rulesJson;
    }
    public static class Attempt {
        public long id, examId, startedAt, deadline;
        public Long submittedAt;
        public String status,clientMode;
        public Integer score;
        public boolean auto;
        @JsonIgnore public String username, token, itemsJson, logs;
        @JsonIgnore public byte[] answer;
    }
    public static class Practice {
        public long id, bankId, createdAt;
        public String title, clazz, notice, bankName, seed;
        public int minutes,total;
        public boolean closed;
        public Set<String> modules;
        public List<Attempt> history = List.of();
        @JsonIgnore public String rulesJson;
    }
    public record Result(Attempt attempt, Exam exam, User user, List<Item> items, String logs, boolean late) {}
    public record Row(User user,Attempt attempt,Map<String,Integer> parts,Integer rank,boolean late){}
    public record Miss(String label,String type,int count){}
    public record Monitor(Exam exam,List<Row> rows,double average,double passRate,double excellentRate,List<Miss> errors){}
    public record Start(Attempt attempt,Exam exam,String token,long now){}
    public record Account(String username,String name,String clazz,String role,String password){}
    public record Publish(String title,String clazz,int minutes,int total,long bankId,String notice,long startAt){}
}
