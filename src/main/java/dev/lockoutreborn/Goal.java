package dev.lockoutreborn;

public record Goal(String kind, String target, int amount, int difficulty, String icon, String title, String description) {
    public String id() { return kind + ":" + target; }
}
