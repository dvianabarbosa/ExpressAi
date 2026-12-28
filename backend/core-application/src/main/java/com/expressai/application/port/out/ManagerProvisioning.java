package com.expressai.application.port.out;

/** Strict Graph checks. No provider bodies or credentials in failures. */
public interface ManagerProvisioning {
  record Phone(String digits, boolean onApp, boolean registered) {
    @Override public String toString() { return "Manager phone"; }
  }
  Phone inspect(String wabaId, String phoneId);
  void register(String phoneId, String pin);
  void subscribe(String wabaId);
}
