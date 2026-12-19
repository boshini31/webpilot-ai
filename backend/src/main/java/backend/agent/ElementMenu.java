package backend.agent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import backend.browser.LinkInfo;
import backend.browser.PageInfo;

/** The numbered list of things the AI may refer to. It can only pick IDs from here. */
public record ElementMenu(String pageUrl, List<MenuItem> items, boolean hasSearchBox) {

    public ElementMenu(String pageUrl, List<MenuItem> items) {
        this(pageUrl, items, false);
    }

    public static ElementMenu from(PageInfo page, int maxItems) {
        List<MenuItem> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (LinkInfo link : page.links()) {
            if (items.size() >= maxItems) {
                break;
            }
            if (!seen.add(link.href())) {
                continue;
            }
            items.add(new MenuItem("L" + (items.size() + 1), link.text(), link.href(), link.internal()));
        }
        return new ElementMenu(page.url(), items, page.hasSearchBox());
    }

    public Optional<MenuItem> find(String id) {
        return items.stream().filter(i -> i.id().equals(id)).findFirst();
    }
}