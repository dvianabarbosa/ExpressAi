package com.expressai.scheduling;

import com.expressai.application.port.in.ProvisionVoicemailUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** One-minute tick re-queueing voicemail provisioning left PENDING for over five minutes (a
 *  restart between save and run, a queue drained by a deploy, or a number attached to a bot whose
 *  voice was already enabled — that path requests without submitting). The run itself happens on
 *  {@code voicemailProvisioningExecutor}; this tick only submits. FAILED rows are never picked up
 *  here: the owner re-applies from the voice panel. Same single-node caveat as
 *  {@link InstagramLabScheduler}. */
@Component
public class VoicemailProvisioningScheduler {

  private static final Logger log = LoggerFactory.getLogger(VoicemailProvisioningScheduler.class);

  private final ProvisionVoicemailUseCase provision;

  public VoicemailProvisioningScheduler(ProvisionVoicemailUseCase provision) {
    this.provision = provision;
  }

  @Scheduled(cron = "${expressai.voice.voicemail.resubmit-cron:0 * * * * *}")
  public void tick() {
    try {
      int resubmitted = provision.resubmitStale();
      if (resubmitted > 0) {
        log.info("voicemail tick: resubmitted={}", resubmitted);
      }
    } catch (RuntimeException ex) {
      log.error("voicemail tick failed", ex);
    }
  }
}
