/*
 * Copyright 2000-2009 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.intellij.java.debugger.impl.ui.breakpoints;

import com.intellij.java.debugger.impl.breakpoints.properties.JavaFieldBreakpointProperties;
import com.intellij.java.debugger.localize.JavaDebuggerLocalize;
import consulo.execution.debug.breakpoint.XLineBreakpoint;
import consulo.execution.debug.breakpoint.ui.XBreakpointCustomPropertiesPanel;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;

/**
 * @author Jeka
 */
public class FieldBreakpointPropertiesPanel extends XBreakpointCustomPropertiesPanel<XLineBreakpoint<JavaFieldBreakpointProperties>> {
    private CheckBox myWatchAccessCheckBox;
    private CheckBox myWatchModificationCheckBox;

    @Override
    @RequiredUIAccess
    public Component getUIComponent() {
        myWatchAccessCheckBox = CheckBox.create(JavaDebuggerLocalize.labelFiledBreakpointPropertiesPanelFieldAccess());
        myWatchModificationCheckBox = CheckBox.create(JavaDebuggerLocalize.labelFiledBreakpointPropertiesPanelFieldModification());
        CheckBoxes.keepOneChecked(myWatchAccessCheckBox, myWatchModificationCheckBox);

        VerticalLayout layout = VerticalLayout.create();
        layout.add(myWatchAccessCheckBox);
        layout.add(myWatchModificationCheckBox);
        return LabeledLayout.create(JavaDebuggerLocalize.labelGroupWatchEvents(), layout);
    }

    @Override
    @RequiredUIAccess
    public void loadFrom(XLineBreakpoint<JavaFieldBreakpointProperties> breakpoint) {
        myWatchAccessCheckBox.setValue(breakpoint.getProperties().WATCH_ACCESS, false);
        myWatchModificationCheckBox.setValue(breakpoint.getProperties().WATCH_MODIFICATION, false);
    }

    @Override
    @RequiredUIAccess
    public void saveTo(XLineBreakpoint<JavaFieldBreakpointProperties> breakpoint) {
        breakpoint.getProperties().WATCH_ACCESS = myWatchAccessCheckBox.getValueOrError();
        breakpoint.getProperties().WATCH_MODIFICATION = myWatchModificationCheckBox.getValueOrError();
    }
}
