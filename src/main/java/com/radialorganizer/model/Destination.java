package com.radialorganizer.model;

public class Destination {
    private int id;
    private String folderName;
    private String folderPath;
    private String shortcut;
    private Integer position;
    private String color;
    private boolean active;

    public Destination() {
        this.active = true;
    }

    public Destination(int id, String folderName, String folderPath, String shortcut, Integer position, String color, boolean active) {
        this.id = id;
        this.folderName = folderName;
        this.folderPath = folderPath;
        this.shortcut = shortcut;
        this.position = position;
        this.color = color;
        this.active = active;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getFolderName() { return folderName; }
    public void setFolderName(String folderName) { this.folderName = folderName; }

    public String getFolderPath() { return folderPath; }
    public void setFolderPath(String folderPath) { this.folderPath = folderPath; }

    public String getShortcut() { return shortcut; }
    public void setShortcut(String shortcut) { this.shortcut = shortcut; }

    public Integer getPosition() { return position; }
    public void setPosition(Integer position) { this.position = position; }

    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
