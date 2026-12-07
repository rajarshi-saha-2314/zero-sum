package com.zerosum.gateway.filter;

import java.net.InetSocketAddress;
import org.springframework.web.server.ServerWebExchange;

/**
 * The real client address. With {@code server.forward-headers-strategy=framework}, Spring has
 * already replaced the remote address with the one from X-Forwarded-For (Vercel -> ngrok -> here).
 */
final class ClientIp {

  private ClientIp() {}

  static String of(ServerWebExchange exchange) {
    InetSocketAddress remote = exchange.getRequest().getRemoteAddress();
    if (remote == null) {
      return "unknown";
    }
    return remote.getAddress() != null
        ? remote.getAddress().getHostAddress()
        : remote.getHostString();
  }
}
