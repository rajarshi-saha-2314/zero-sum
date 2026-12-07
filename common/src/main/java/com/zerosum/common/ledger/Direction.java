package com.zerosum.common.ledger;

/**
 * Side of a journal line. Customer accounts are what the bank owes, so a CREDIT increases an
 * account's balance and a DEBIT decreases it: balance = credits - debits.
 */
public enum Direction {
  DEBIT,
  CREDIT
}
