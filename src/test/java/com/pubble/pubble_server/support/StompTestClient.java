package com.pubble.pubble_server.support;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

// 통합 테스트용 WebSocket 클라이언트. STOMP 프레임을 원문 그대로 주고받아 서버의 실제 응답과 종료를 확인한다
public final class StompTestClient implements WebSocket.Listener, AutoCloseable {

    // heart-beat 간격(10초)보다 넉넉하게 잡는다
    private static final long TIMEOUT_SECONDS = 20;

    private final BlockingQueue<String> frames = new LinkedBlockingQueue<>();
    private final CompletableFuture<Integer> closeCode = new CompletableFuture<>();
    private final StringBuilder partial = new StringBuilder();
    private WebSocket webSocket;

    private StompTestClient() {
    }

    // origin이 null이면 Origin 헤더를 보내지 않는다 (앱 등 브라우저가 아닌 클라이언트)
    public static StompTestClient open(int port, String origin) {
        return open(port, origin, null);
    }

    // httpAuthorization은 STOMP가 아니라 HTTP 접속 요청에 넣는 Authorization 헤더
    public static StompTestClient open(int port, String origin, String httpAuthorization) {
        StompTestClient client = new StompTestClient();
        WebSocket.Builder builder = HttpClient.newHttpClient().newWebSocketBuilder();
        if (origin != null) {
            builder.header("Origin", origin);
        }
        if (httpAuthorization != null) {
            builder.header("Authorization", httpAuthorization);
        }
        client.webSocket = builder.buildAsync(URI.create("ws://localhost:" + port + "/ws"), client)
                .orTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS).join();
        return client;
    }

    // WebSocket 전환에 성공하면 101, 거절되면 서버가 준 HTTP 상태 코드
    public static int handshakeStatus(int port, String origin) {
        try (StompTestClient ignored = open(port, origin)) {
            return 101;
        } catch (CompletionException e) {
            if (e.getCause() instanceof WebSocketHandshakeException handshakeException) {
                return handshakeException.getResponse().statusCode();
            }
            throw e;
        }
    }

    public void send(String frame) {
        webSocket.sendText(frame, true).orTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS).join();
    }

    public String receive() throws InterruptedException {
        String frame = frames.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        if (frame == null) {
            throw new AssertionError("서버 응답이 " + TIMEOUT_SECONDS + "초 안에 오지 않음");
        }
        return frame;
    }

    // 아직 꺼내지 않은 응답이 있는지. 종료를 기다린 뒤 호출하면 추가 응답이 없었는지 확인할 수 있다
    public boolean hasMoreFrames() {
        return !frames.isEmpty();
    }

    public int awaitCloseCode() {
        return closeCode.orTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS).join();
    }

    @Override
    public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
        partial.append(data);
        if (last) {
            frames.add(partial.toString());
            partial.setLength(0);
        }
        socket.request(1);
        return null;
    }

    @Override
    public CompletionStage<?> onClose(WebSocket socket, int statusCode, String reason) {
        closeCode.complete(statusCode);
        return null;
    }

    @Override
    public void onError(WebSocket socket, Throwable error) {
        closeCode.completeExceptionally(error);
    }

    @Override
    public void close() {
        webSocket.abort();
    }
}
