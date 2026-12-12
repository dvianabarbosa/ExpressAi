package com.expressai.application.port.out;

/** Reads a business website and writes the knowledge brief a customer bot will rely on. One
 *  call per website change or owner refresh — never on the message path. */
public interface WebsiteKnowledgeGateway {

  /** @return the brief, at most {@code WebsiteKnowledge.MAX_BRIEF_CHARS} after the caller's cap
   *  @throws WebsiteKnowledgeException when the site is unreachable, has no usable content,
   *      or the provider failed — the message is what the owner sees on the status pill. */
  String fetchBrief(String websiteUrl, String language, String businessName);
}
