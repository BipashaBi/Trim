package com.bipasha.trim.domain;

public class Failure extends RuntimeException {
  public final int status;
  public final int retry;

  public Failure(int status, String message) {
    this(status, message, 0);
  }

  public Failure(int status, String message, int retry) {
    super(message);
    this.status = status;
    this.retry = retry;
  }

  public static Failure missing() {
    return new Failure(404, "This link is unavailable.");
  }

  public static Failure invalid(String message) {
    return new Failure(400, message);
  }
}
