package com.intellij.ui;

import javax.swing.JComponent;
import javax.swing.JPanel;

public class OnePixelSplitter extends JPanel {
    private JComponent firstComponent;
    private JComponent secondComponent;

    public OnePixelSplitter(boolean vertical, String key, float proportion) {
    }

    public void setFirstComponent(JComponent component) {
        this.firstComponent = component;
    }

    public JComponent getFirstComponent() {
        return firstComponent;
    }

    public void setSecondComponent(JComponent component) {
        this.secondComponent = component;
    }

    public JComponent getSecondComponent() {
        return secondComponent;
    }
}
