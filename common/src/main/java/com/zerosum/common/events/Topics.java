package com.zerosum.common.events;

/** Kafka topic names. Every message is keyed by transfer id (or account id), keeping its order. */
public final class Topics {

  public static final String ACCOUNT_COMMANDS = "zerosum.account.commands";
  public static final String ACCOUNT_EVENTS = "zerosum.account.events";
  public static final String LEDGER_COMMANDS = "zerosum.ledger.commands";
  public static final String TRANSFER_EVENTS = "zerosum.transfer.events";

  private Topics() {}
}
