package com.expressai.application.port.out;

import com.expressai.domain.entity.VoiceCall;
import java.util.Optional;

public interface VoiceCallRepository {

  /** Inserts {@code call}. Two concurrent write-backs for the same {@code externalCallId} can
   *  both pass {@code RecordVoiceCallService}'s pre-check and race here on the unique constraint;
   *  the loser MUST throw (a {@code RuntimeException} — typically
   *  {@code org.springframework.dao.DataIntegrityViolationException} from a real adapter) rather
   *  than silently overwrite or return some other row. {@code RecordVoiceCallService} recovers
   *  by catching and re-reading via {@link #findByExternalCallId} in a fresh call — the
   *  implementation must not attempt that lookup itself inside the same failed insert's
   *  transaction (see {@code VoiceCallRepositoryAdapter} for why: once the underlying transaction
   *  is aborted, further statements in it fail too). */
  VoiceCall save(VoiceCall call);

  /** Looks up a call by the telephony side's own id (a LiveKit {@code SCL_...} id), unique per
   *  row. {@code RecordVoiceCallService} calls this first so a retried write-back is recognised
   *  and turned into a no-op instead of a duplicate row and a duplicate customer-visible bubble. */
  Optional<VoiceCall> findByExternalCallId(String externalCallId);
}
