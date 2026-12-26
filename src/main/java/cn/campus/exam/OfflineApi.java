package cn.campus.exam;

import com.fasterxml.jackson.databind.*;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import static java.net.http.HttpRequest.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Cookie login for receiving a paper. Queued submissions only carry a per-attempt token. */
final class OfflineApi {
    static final ObjectMapper JSON = new ObjectMapper().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    private static volatile HttpClient submissionClient;
    private static synchronized HttpClient client() {
        // Do not initialize network I/O while loading an offline journal or scoring.
        if (submissionClient == null)
            submissionClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
        return submissionClient;
    }
    private final HttpClient session = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4))
            .cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).build();
    final String server;

    OfflineApi(String address) throws IOException {
        server = validated(address);
    }

    static String validated(String address) throws IOException {
        URI url;
        try {
            url = URI.create(address.trim().replaceFirst("/+$",""));
        } catch (IllegalArgumentException e) {
            throw new IOException("请输入包含 http:// 或 https:// 的教师端地址");
        }
        if (url.getHost() == null || !("http".equalsIgnoreCase(url.getScheme()) || "https".equalsIgnoreCase(url.getScheme()))
                || url.getRawUserInfo() != null || !url.getPath().isEmpty() || url.getQuery() != null || url.getFragment() != null)
            throw new IOException("仅填写教师端协议、内网主机地址与端口");
        for (InetAddress ip : InetAddress.getAllByName(url.getHost())) {
            boolean ula = ip instanceof Inet6Address && (ip.getAddress()[0] & 254) == 252;
            if (!(ip.isLoopbackAddress() || ip.isSiteLocalAddress() || ula)) throw new IOException("仅支持回环或内网地址");
        }
        return url.toString();
    }

    private static byte[] execute(HttpClient client, HttpRequest request) throws IOException, InterruptedException {
        HttpResponse<byte[]> response;
        try {
            response = client.send(request,HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            throw new IOException("无法连接教师端，请检查地址、机房网络及证书",e);
        }
        byte[] body = response.body();
        if (response.statusCode() < 200 || response.statusCode() > 299) {
            String message = "教师端返回 HTTP " + response.statusCode();
            try { message = JSON.readTree(body).path("message").asText(message); } catch (Exception ignored) {}
            throw new IOException(message);
        }
        return body;
    }

    private Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(server+"/api/"+path)).timeout(Duration.ofSeconds(12));
    }

    private JsonNode post(String path, Object body) throws Exception {
        return JSON.readTree(execute(session, request(path).header("Content-Type","application/json")
                .POST(BodyPublishers.ofByteArray(JSON.writeValueAsBytes(body))).build()));
    }
    JsonNode login(String number, String name) throws Exception {
        return post("login",Map.of("username",number,"name",name));
    }
    private volatile WebSocket socket;
    private volatile boolean closed;
    void syncChannel(java.util.function.Consumer<String> notification){
        if(closed)return;
        try{
            execute(session,request("pulse").GET().build());
            if(socket!=null&&!socket.isInputClosed()&&!socket.isOutputClosed()){
                socket.sendText("keep",true);return;
            }
            WebSocket connected=session.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(4))
                .buildAsync(URI.create(server.replaceFirst("^http","ws")+"/api/live"),new WebSocket.Listener(){
                    @Override public java.util.concurrent.CompletionStage<?> onText(WebSocket s,CharSequence data,boolean last){
                        String topic=data.toString();
                        if(!closed&&(topic.equals("EXAM")||topic.equals("PRACTICE")))notification.accept(topic);
                        s.request(1);return null;
                    }
                }).get(5,java.util.concurrent.TimeUnit.SECONDS);
            socket=connected;if(closed)connected.abort();
        }catch(Exception ignored){/* The regular task poll remains available. */}
    }
    void signOut(){
        closed=true;
        if(socket!=null)socket.abort();
        try{post("logout",Map.of());}catch(Exception ignored){}
    }
    JsonNode practices() throws Exception {
        return JSON.readTree(execute(session,request("practices").GET().build()));
    }
    JsonNode openPractice(long id) throws Exception { return post("practices/"+id+"/open", Map.of()); }
    JsonNode exams() throws Exception {
        return JSON.readTree(execute(session,request("exams").GET().build()));
    }
    JsonNode start(long id) throws Exception {
        return post("exams/"+id+"/start?client=DESKTOP", Map.of());
    }
    byte[] materials(long id) throws Exception {
        return execute(session,request("exams/"+id+"/materials").GET().build());
    }

    static JsonNode upload(String server,long attempt,String token,String logs,boolean auto,byte[] zip) throws Exception {
        return upload(server,attempt,token,logs,auto,zip,Map.of());
    }
    static JsonNode upload(String server,long attempt,String token,String logs,boolean auto,byte[] zip,Map<Integer,String> answers) throws Exception {
        String sep = "WPS-" + UUID.randomUUID();
        String part = "--" + sep + "\r\nContent-Disposition: form-data; name=\"";
        var body = BodyPublishers.concat(
                BodyPublishers.ofString(part+"auto\"\r\n\r\n"+auto+"\r\n"
                        +part+"answers\"\r\n\r\n"+JSON.writeValueAsString(answers)+"\r\n"
                        +part+"logs\"\r\nContent-Type: text/plain; charset=UTF-8\r\n\r\n"+logs+"\r\n"
                        +part+"file\"; filename=\"work.zip\"\r\nContent-Type: application/zip\r\n\r\n", UTF_8),
                BodyPublishers.ofByteArray(zip),BodyPublishers.ofString("\r\n--"+sep+"--\r\n"));
        var request = HttpRequest.newBuilder(URI.create(validated(server)+"/api/attempts/"+attempt+"/submit"))
                .header("X-Submit-Token",token).header("Content-Type","multipart/form-data; boundary="+sep)
                .timeout(Duration.ofSeconds(40)).POST(body).build();
        JsonNode result = JSON.readTree(execute(client(),request));
        if (result.path("attempt").path("id").asLong(-1)!=attempt
                || !"SUBMITTED".equals(result.path("attempt").path("status").asText()))
            throw new IOException("未收到交卷确认");
        return result;
    }
}
