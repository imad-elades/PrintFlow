package com.printflow.assistant.llm;

/** role is "user" or "assistant". */
public record ChatMessage(String role, String content) {}
