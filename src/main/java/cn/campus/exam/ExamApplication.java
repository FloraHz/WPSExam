package cn.campus.exam;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import java.nio.file.*;
import java.security.SecureRandom;
import java.util.HexFormat;

@SpringBootApplication
public class ExamApplication {
    public static void main(String[] args) throws Exception {
        if(args.length>0 && "--prepare-student".equals(args[0])){
            if(ClientUpdate.prepare(ClientUpdate.DIST,ClientUpdate.VERSION))System.exit(42);
            return;
        }
        if (args.length > 0 && "--student".equals(args[0])) {
            if(!ClientUpdate.configured(ClientUpdate.DIST).isBlank()){
                try{javax.net.ssl.SSLContext.setDefault(ClientUpdate.trust(ClientUpdate.DIST));}
                catch(Exception e){System.err.println("Check the teacher certificate before connecting.");}
            }
            OfflineClient.main(args);
            return;
        }
        // H2 AES uses a file password and a separate user password.
        if(args.length==1 && "--room".equals(args[0]))RoomSetup.configure();
        if (System.getenv("EXAM_DB_PASSWORD") == null && System.getProperty("EXAM_DB_PASSWORD")==null) {
            Path key = Path.of("data", "db.key");
            Files.createDirectories(key.getParent());
            if (Files.notExists(key)) {
                byte[] bytes = new byte[48];
                new SecureRandom().nextBytes(bytes);
                String hex = HexFormat.of().formatHex(bytes);
                Files.writeString(key, hex.substring(0,48)+" "+hex.substring(48), StandardOpenOption.CREATE_NEW);
            }
            System.setProperty("EXAM_DB_PASSWORD", Files.readString(key).strip());
        }
        SpringApplication app = new SpringApplication(ExamApplication.class);
        Path data = Path.of("data");
        if (System.getProperty("os.name").startsWith("Windows") && Files.isDirectory(data) && !Files.isWritable(data)) {
            org.h2.store.fs.FilePath.register(new CampusFilePath());
            app.setDefaultProperties(java.util.Map.of("exam.db-scheme", "campusfile"));
        }
        app.run(args);
    }

    @Bean
    BCryptPasswordEncoder passwords() { return new BCryptPasswordEncoder(); }
}
