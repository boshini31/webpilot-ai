package backend.browser;

@FunctionalInterface
public interface AgentTask<T> {
    T run(AgentBrowser browser);
}