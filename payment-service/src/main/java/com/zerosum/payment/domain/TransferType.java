package com.zerosum.payment.domain;

/**
 * DOMESTIC or a simulated cross-border payment. Both stay inside ZeroSum and in INR; the type only
 * drives the fee (real FX is out of scope).
 */
public enum TransferType {
  DOMESTIC,
  INTERNATIONAL
}
