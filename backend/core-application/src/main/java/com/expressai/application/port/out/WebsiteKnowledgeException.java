package com.expressai.application.port.out;

public class WebsiteKnowledgeException extends RuntimeException {
  public WebsiteKnowledgeException(String message) { super(message); }
  public WebsiteKnowledgeException(String message, Throwable cause) { super(message, cause); }
}
