package backend.agent;

import java.net.URI;
import java.util.HashSet;
import java.util.Set;

public class AgentSession {
    private int searches;
    private final String siteHost;
    private final int maxActions;
    private int actionsTaken;
    private final Set<String> visited = new HashSet<>();

    public AgentSession(String siteHost, int maxActions) {
        this.siteHost = siteHost;
        this.maxActions = maxActions;
    }

    public String siteHost() {
        return siteHost;
    }

    public int maxActions() {
        return maxActions;
    }

    public int actionsTaken() {
        return actionsTaken;
    }

    public void recordAction() {
        actionsTaken++;
    }

        public int searchesTaken() {
        return searches;
    }

    public void recordSearch() {
        searches++;
    }
    
    public void recordVisit(String url) {
        visited.add(normalize(url));
    }

    public boolean hasVisited(String url) {
        return visited.contains(normalize(url));
    }

    public boolean isSameSite(String url) {
        try {
            String host = URI.create(url).getHost();
            return host != null && siteHost != null && stripWww(host).equalsIgnoreCase(stripWww(siteHost));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** Same page with or without #fragment or trailing slash counts as one page. */
    public static String normalize(String url) {
        int hash = url.indexOf('#');
        String s = hash >= 0 ? url.substring(0, hash) : url;
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    private static String stripWww(String host) {
        return host.toLowerCase().startsWith("www.") ? host.substring(4) : host;
    }
}