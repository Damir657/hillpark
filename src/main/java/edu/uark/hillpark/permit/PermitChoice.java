package edu.uark.hillpark.permit;

// Claude's assistance: record for the user's permit choice
public record PermitChoice(PermitType type, String detail, boolean includePay, boolean needsAda) { }
