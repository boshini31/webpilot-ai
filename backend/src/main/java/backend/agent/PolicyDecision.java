package backend.agent;

public record PolicyDecision(Verdict verdict, String rule, String message) {

    public enum Verdict {
        ALLOW, DENY, REQUIRES_APPROVAL
    }

    public static PolicyDecision allow(String rule, String message) {
        return new PolicyDecision(Verdict.ALLOW, rule, message);
    }

    public static PolicyDecision deny(String rule, String message) {
        return new PolicyDecision(Verdict.DENY, rule, message);
    }

    public static PolicyDecision needsApproval(String rule, String message) {
        return new PolicyDecision(Verdict.REQUIRES_APPROVAL, rule, message);
    }
}