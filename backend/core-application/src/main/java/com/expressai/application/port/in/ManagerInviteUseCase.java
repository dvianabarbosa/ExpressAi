package com.expressai.application.port.in;

import com.expressai.domain.id.UserId;

public interface ManagerInviteUseCase {
  enum State { NONE, WAITING, SENT, FAILED, DECLINED, LINKED }
  /** @param available whether this account has a manager number or can wait for one
   *  @param templateReady false only while its number's first message is not approved by Meta */
  record Status(State state, String maskedPhone, boolean available, boolean templateReady) {}

  Status status(UserId user);
  Status invite(UserId user, String phone);
}
