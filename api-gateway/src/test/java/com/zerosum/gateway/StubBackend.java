package com.zerosum.gateway;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Stands in for the three services: echoes which one was hit and the headers it received. */
final class StubBackend {

  static final HttpServer SERVER;
  static final Map<String, String> LAST_HEADERS = new ConcurrentHashMap<>();

  static {
    try {
      SERVER = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    SERVER.createContext(
        "/",
        exchange -> {
          LAST_HEADERS.clear();
          exchange
              .getRequestHeaders()
              .forEach((k, v) -> LAST_HEADERS.put(k.toLowerCase(), v.get(0)));
          byte[] body =
              ("{\"path\":\"" + exchange.getRequestURI().getPath() + "\"}")
                  .getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.close();
        });
    SERVER.start();
  }

  static String url() {
    return "http://127.0.0.1:" + SERVER.getAddress().getPort();
  }

  private StubBackend() {}
}
