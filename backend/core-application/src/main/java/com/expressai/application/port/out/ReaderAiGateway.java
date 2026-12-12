package com.expressai.application.port.out;

/** The reading sub-agent: one call in its own context, no tools, so nothing it reads can make
 *  anything happen. */
public interface ReaderAiGateway {

  /** @param question what the supervisor wants to know
   *  @param material the transcripts, already wrapped as untrusted data
   *  @return the summary, possibly empty
   *  @throws RuntimeException when the call fails or the account may not spend */
  String summarise(String question, String material);
}
