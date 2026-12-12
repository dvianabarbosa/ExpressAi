package com.expressai.application.port.out;

/** A speech or Meta failure while provisioning voicemail. The message is owner-facing: it is
 *  what lands in {@code bots.voicemail_error} and on the status pill. */
public class VoicemailProvisioningException extends RuntimeException {
  public VoicemailProvisioningException(String message) { super(message); }
  public VoicemailProvisioningException(String message, Throwable cause) { super(message, cause); }
}
