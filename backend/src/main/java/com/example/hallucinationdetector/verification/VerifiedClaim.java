package com.example.hallucinationdetector.verification;
/** A claim together with its verdict, source and explanation. */
public class VerifiedClaim {
    private final String text, label, source, explanation;

    public VerifiedClaim(String text, String label, String source, String explanation) {
        this.text = text;
        this.label = label;
        this.source = source;
        this.explanation = explanation;
    }

    public String getText() { return text; }
    public String getLabel() { return label; }
    public String getSource() { return source; }
    public String getExplanation() { return explanation; }
}
