package com.intellij.ui;

import javax.swing.JComponent;
import javax.swing.JSplitPane;

public class OnePixelSplitter extends JSplitPane {
    public OnePixelSplitter(boolean vertical, String key, float proportion) {
        super(vertical ? VERTICAL_SPLIT : HORIZONTAL_SPLIT);
        setResizeWeight(proportion);
    }

    public void setFirstComponent(JComponent component) {
        setLeftComponent(component);
    }

    public JComponent getFirstComponent() {
        return (JComponent) getLeftComponent();
    }

    public void setSecondComponent(JComponent component) {
        setRightComponent(component);
    }

    public JComponent getSecondComponent() {
        return (JComponent) getRightComponent();
    }
}
