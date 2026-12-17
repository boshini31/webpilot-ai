package backend.agent;

public record AgentAction(ActionType type, String targetId, String argument, String reason) {
}