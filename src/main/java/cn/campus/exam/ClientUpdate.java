package cn.campus.exam;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.*;
import java.time.Duration;
import java.util.*;
import java.util.jar.JarFile;
import javax.net.ssl.*;

/** Only a teacher-provisioned HTTPS endpoint can provide client updates. */
final class ClientUpdate {
    private ClientUpdate(){}
    static final String VERSION="2.3.0";
    static final Path DIST=Path.of("dist");
    static final long LIMIT=128L<<20;
    record Release(String version,long size,String sha256){}
    static String configured(Path dir){
        try{
            var addr=Files.readString(dir.resolve("server.txt")).strip();
            if(!addr.startsWith("https://")||!Files.isRegularFile(dir.resolve("teacher.cer")))return "";
            return addr;
        }catch(IOException e){return "";}
    }
    static SSLContext trust(Path dir)throws Exception{
        X509Certificate leaf;
        try(var in=Files.newInputStream(dir.resolve("teacher.cer"))){
            leaf=(X509Certificate)CertificateFactory.getInstance("X.509").generateCertificate(in);
        }
        leaf.checkValidity();
        var store=KeyStore.getInstance("PKCS12");
        store.load(null,null);store.setCertificateEntry("teacher",leaf);
        var tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tm.init(store);
        var ctx=SSLContext.getInstance("TLS");ctx.init(null,tm.getTrustManagers(),null);
        return ctx;
    }
    static String digest(Path file)throws Exception{
        var md=MessageDigest.getInstance("SHA-256");
        try(var stream=new DigestInputStream(Files.newInputStream(file),md)){stream.transferTo(OutputStream.nullOutputStream());}
        return HexFormat.of().formatHex(md.digest());
    }
    static String version(Path file)throws Exception{
        try(var jar=new JarFile(file.toFile())){
            var attrs=jar.getManifest().getMainAttributes();
            if(!ExamApplication.class.getName().equals(attrs.getValue("Start-Class")) ||
                    jar.getEntry("BOOT-INF/classes/cn/campus/exam/OfflineClient.class")==null)
                throw new IOException("Invalid WPS student program");
            return attrs.getValue("Implementation-Version");
        }
    }
    static boolean newer(String candidate,String local){
        if(candidate==null||local==null||!candidate.matches("[0-9]{1,6}(\\.[0-9]{1,6}){2}")||
                !local.matches("[0-9]{1,6}(\\.[0-9]{1,6}){2}"))return false;
        String[] a=candidate.split("\\."),b=local.split("\\.");
        for(int i=0;i<3;i++){
            int cmp=Integer.compare(Integer.parseInt(a[i]),Integer.parseInt(b[i]));
            if(cmp!=0)return cmp>0;
        }
        return false;
    }
    static boolean prepare(Path dir,String installed){
        String host=configured(dir);
        if(host.isEmpty())return false;
        Path latest=dir.resolve("student-new.jar");
        boolean cached=false;
        try{
            if(Files.isRegularFile(latest)){
                String v=version(latest);
                if(newer(v,installed)){installed=v;cached=true;}
            }
        }catch(Exception ignored){}
        try{
            String server=OfflineApi.validated(host);
            var http=HttpClient.newBuilder().sslContext(trust(dir)).connectTimeout(Duration.ofSeconds(3))
                    .followRedirects(HttpClient.Redirect.NEVER).build();
            var metadata=HttpRequest.newBuilder(URI.create(server+"/client/release")).timeout(Duration.ofSeconds(5)).build();
            var response=http.send(metadata,HttpResponse.BodyHandlers.ofByteArray());
            if(response.statusCode()!=200)throw new IOException("Release unavailable");
            Release release=OfflineApi.JSON.readValue(response.body(),Release.class);
            if(!newer(release.version(),installed))return cached;
            if(release.size()<=0||release.size()>LIMIT)throw new IOException("Unexpected file size");
            Path tmp=Files.createTempFile(dir,"student-",".part");
            try{
                var download=HttpRequest.newBuilder(URI.create(server+"/client/program")).timeout(Duration.ofSeconds(90)).build();
                var result=http.send(download,resp->resp.statusCode()==200 &&
                    resp.headers().firstValueAsLong("Content-Length").orElse(-1)==release.size()
                        ? HttpResponse.BodyHandlers.ofFile(tmp).apply(resp)
                        : HttpResponse.BodySubscribers.replacing((Path)null));
                if(result.body()==null||Files.size(tmp)!=release.size()||!digest(tmp).equals(release.sha256())
                        ||!release.version().equals(version(tmp)))throw new IOException("Update verification failed");
                Files.move(tmp,latest,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                System.out.println("Student client updated to "+release.version());
                return true;
            }finally{Files.deleteIfExists(tmp);}
        }catch(Exception e){System.out.println("Update unavailable. Continuing with local version.");return cached;}
    }
}
