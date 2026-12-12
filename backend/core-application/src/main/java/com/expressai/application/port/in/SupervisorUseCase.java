package com.expressai.application.port.in;

/** The assistant looking at its channels without being asked. */
public interface SupervisorUseCase {

  /** One pass: collect what happened, email what is urgent, run the wakes and briefs that are
   *  due, and give up on runs that never finished. */
  void tick();
}
