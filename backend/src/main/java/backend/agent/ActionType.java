package backend.agent;

public enum ActionType {
    OPEN_LINK,   // open a link from the menu, by its ID
    SCROLL, 
    SEARCH,     // argument: UP or DOWN
    GO_BACK,
    FINISH
}