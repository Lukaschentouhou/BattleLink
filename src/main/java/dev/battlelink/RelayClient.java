package dev.battlelink;

import com.google.gson.*;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.zip.*;

public final class RelayClient {
  private final HttpClient http =
      HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
  private volatile WebSocket socket;
  private volatile boolean connecting, ready;
  private volatile long retryAt;
  private int attempts;
  private final AtomicInteger generation = new AtomicInteger();
  private final AtomicBoolean sending = new AtomicBoolean();
  private final ArrayBlockingQueue<String> events = new ArrayBlockingQueue<>(32);
  private final AtomicReference<String> observation = new AtomicReference<>();
  public final AtomicReference<String> state = new AtomicReference<>();
  public final ArrayBlockingQueue<String> notices = new ArrayBlockingQueue<>(32);
  public volatile String status = "离线";

  public boolean ready() {
    return ready;
  }

  public void connect(Config cfg, String uuid, String name, String server) {
    if (ready || connecting || System.currentTimeMillis() < retryAt) return;
    URI uri;
    try {
      uri = URI.create(cfg.relay);
      String host = uri.getHost();
      if (host == null
          || !("wss".equals(uri.getScheme())
              || "ws".equals(uri.getScheme())
                  && ("127.0.0.1".equals(host)
                      || "localhost".equals(host)
                      || "[::1]".equals(host)))) throw new IllegalArgumentException();
    } catch (Exception e) {
      status = "地址无效（远程需 wss）";
      retryAt = System.currentTimeMillis() + 60000;
      return;
    }
    connecting = true;
    status = "连接中";
    int epoch = generation.incrementAndGet();
    JsonObject hello = new JsonObject();
    hello.addProperty("type", "hello");
    hello.addProperty("protocol", 1);
    hello.addProperty("compression", "gzip");
    hello.addProperty("uuid", uuid);
    hello.addProperty("name", name);
    hello.addProperty("server", server);
    hello.addProperty("room", cfg.room);
    hello.addProperty("token", cfg.token);
    http.newWebSocketBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .buildAsync(
            uri,
            new WebSocket.Listener() {
              private final StringBuilder buffer = new StringBuilder();
              private final ByteArrayOutputStream binary = new ByteArrayOutputStream();

              public void onOpen(WebSocket ws) {
                if (epoch != generation.get()) {
                  ws.abort();
                  return;
                }
                socket = ws;
                ws.sendText(hello.toString(), true);
                ws.request(1);
              }

              public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
                if (epoch != generation.get()) return null;
                if (buffer.length() + data.length() > 524288) {
                  ws.abort();
                  failed(epoch, "数据过大");
                  return null;
                }
                buffer.append(data);
                if (last) {
                  String raw = buffer.toString();
                  buffer.setLength(0);
                  try {
                    JsonObject o = JsonParser.parseString(raw).getAsJsonObject();
                    switch (o.get("type").getAsString()) {
                      case "welcome" -> {
                        ready = true;
                        connecting = false;
                        attempts = 0;
                        status = "已连接";
                      }
                      case "state" -> state.set(raw);
                      case "notice" -> {
                        String t = o.get("text").getAsString();
                        if (t.length() < 256) notices.offer(t);
                      }
                    }
                  } catch (Exception e) {
                    ws.abort();
                    failed(epoch, "协议错误");
                  }
                }
                ws.request(1);
                return null;
              }

              public CompletionStage<?> onBinary(WebSocket ws, ByteBuffer data, boolean last) {
                if (epoch != generation.get()) return null;
                if (binary.size() + data.remaining() > 131072) {
                  ws.abort();
                  failed(epoch, "Oversized packet");
                  return null;
                }
                byte[] part = new byte[data.remaining()];
                data.get(part);
                binary.writeBytes(part);
                if (last) {
                  try (var gz =
                      new GZIPInputStream(new ByteArrayInputStream(binary.toByteArray()))) {
                    byte[] bytes = gz.readNBytes(524289);
                    if (bytes.length > 524288) throw new IOException("oversized state");
                    state.set(new String(bytes, StandardCharsets.UTF_8));
                  } catch (IOException e) {
                    ws.abort();
                    failed(epoch, "Invalid compressed packet");
                  } finally {
                    binary.reset();
                  }
                }
                ws.request(1);
                return null;
              }

              public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
                failed(epoch, code == 1008 ? "认证失败 / 身份已在线" : "连接断开");
                return null;
              }

              public void onError(WebSocket ws, Throwable error) {
                failed(epoch, "连接失败");
              }
            })
        .exceptionally(
            e -> {
              failed(epoch, "连接失败");
              return null;
            });
  }

  private void failed(int epoch, String reason) {
    if (epoch != generation.get()) return;
    ready = false;
    connecting = false;
    socket = null;
    state.set(null);
    events.clear();
    observation.set(null);
    sending.set(false);
    status = reason;
    retryAt = System.currentTimeMillis() + Math.min(60000, 5000L << Math.min(attempts++, 4));
  }

  public boolean send(JsonObject o) {
    if (!ready || socket == null) return false;
    String text = o.toString();
    if ("observe".equals(o.get("type").getAsString())) observation.set(text);
    else if (!events.offer(text)) return false;
    drain();
    return true;
  }

  private void drain() {
    WebSocket ws = socket;
    if (!ready || ws == null || !sending.compareAndSet(false, true)) return;
    int epoch = generation.get();
    String text = events.poll();
    if (text == null) text = observation.getAndSet(null);
    if (text == null) {
      sending.set(false);
      if (!events.isEmpty() || observation.get() != null) drain();
      return;
    }
    CompletableFuture<WebSocket> future;
    try {
      if (text.length() > 1024) {
        var bytes = new ByteArrayOutputStream();
        try (var gz = new GZIPOutputStream(bytes)) {
          gz.write(text.getBytes(StandardCharsets.UTF_8));
        }
        future = ws.sendBinary(ByteBuffer.wrap(bytes.toByteArray()), true);
      } else future = ws.sendText(text, true);
    } catch (Exception ex) {
      sending.set(false);
      failed(epoch, "Send failed");
      return;
    }
    future.whenComplete(
        (v, e) -> {
          if (epoch == generation.get()) {
            sending.set(false);
            if (e != null) failed(epoch, "Send failed");
            else drain();
          }
        });
  }

  public void disconnect() {
    generation.incrementAndGet();
    WebSocket ws = socket;
    socket = null;
    ready = false;
    connecting = false;
    sending.set(false);
    state.set(null);
    notices.clear();
    events.clear();
    observation.set(null);
    retryAt = 0;
    attempts = 0;
    status = "离线";
    if (ws != null) ws.abort();
  }
}
