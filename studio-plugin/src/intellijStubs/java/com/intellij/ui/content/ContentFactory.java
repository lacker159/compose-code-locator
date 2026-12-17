package com.intellij.ui.content;

import javax.swing.JComponent;

public interface ContentFactory {
    static ContentFactory getInstance() {
        return (component, displayName, isLockable) -> new Content() {};
    }

    Content createContent(JComponent component, String displayName, boolean isLockable);
}
