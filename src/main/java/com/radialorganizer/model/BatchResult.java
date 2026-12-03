package com.radialorganizer.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class BatchResult {
    private final List<SortResult> results = new ArrayList<>();
    private boolean cancelled;

    public void add(SortResult result) {
        results.add(result);
    }

    public List<SortResult> getResults() {
        return Collections.unmodifiableList(results);
    }

    public long getMovedCount() {
        return results.stream().filter(SortResult::isSuccess).count();
    }

    public long getSkippedCount() {
        return results.stream().filter(SortResult::isSkipped).count();
    }

    public long getFailedCount() {
        return results.stream().filter(SortResult::isFailed).count();
    }

    public boolean isCancelled() { return cancelled; }
    public void setCancelled(boolean cancelled) { this.cancelled = cancelled; }
}
