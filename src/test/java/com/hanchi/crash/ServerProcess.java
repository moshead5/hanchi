package com.hanchi.crash;

import java.io.File;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.testcontainers.mysql.MySQLContainer;

/** 테스트와 다른 프로세스로 띄운 실제 서버. 강제로 종료하면 정리할 틈 없이 죽는다. */
class ServerProcess implements AutoCloseable {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(5)).build();

    private final Process process;
    private final int port;

    private ServerProcess(Process process, int port) {
        this.process = process;
        this.port = port;
    }

    static ServerProcess start(MySQLContainer mysql) throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        Path log = Path.of("build", "crash-test", "server-" + port + ".log");
        Files.createDirectories(log.getParent());
        ProcessBuilder builder = new ProcessBuilder(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "com.hanchi.HanchiApplication",
                "--server.port=" + port,
                "--spring.datasource.url=" + mysql.getJdbcUrl(),
                "--spring.datasource.username=" + mysql.getUsername(),
                "--hanchi.settlement.auto=true",
                "--hanchi.settlement.check-cron=*/5 * * * * *",
                "--hanchi.scheduled-transfer.auto=true",
                "--hanchi.scheduled-transfer.check-interval=1s",
                "--hanchi.rate-limit.sign-up-per-ip.limit=1000",
                "--hanchi.rate-limit.login-per-ip.limit=1000"));
        // 명령줄 길이 제한(Windows)과 비밀번호 노출을 피하려고 환경 변수로 넘긴다.
        builder.environment().put("CLASSPATH", System.getProperty("java.class.path"));
        builder.environment().put("SPRING_DATASOURCE_PASSWORD", mysql.getPassword());
        File output = log.toFile();
        ServerProcess server = new ServerProcess(
                builder.redirectErrorStream(true).redirectOutput(output).start(), port);
        server.awaitReady(log);
        return server;
    }

    private void awaitReady(Path log) throws Exception {
        for (int i = 0; i < 600; i++) {
            if (!process.isAlive()) {
                break;
            }
            try {
                if (send("GET", "/actuator/health", null, null, null).statusCode() == 200) {
                    return;
                }
            } catch (IOException e) {
                // 아직 포트를 열지 않았다.
            }
            Thread.sleep(100);
        }
        close();
        throw new IllegalStateException("서버가 켜지지 않았습니다. 로그: " + log.toAbsolutePath());
    }

    HttpResponse<String> send(String method, String path, String token, String idempotencyKey, String body)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .method(method, body == null
                        ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    /** Linux와 macOS에서는 kill -9와 같다. */
    void kill() throws InterruptedException {
        process.destroyForcibly().waitFor();
    }

    @Override
    public void close() throws InterruptedException {
        kill();
    }
}
