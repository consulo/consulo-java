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

import com.intellij.java.debugger.impl.breakpoints.properties.JavaMethodBreakpointProperties;
import com.intellij.java.debugger.localize.JavaDebuggerLocalize;
import consulo.execution.debug.breakpoint.XBreakpoint;
import consulo.execution.debug.breakpoint.ui.XBreakpointCustomPropertiesPanel;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;

/**
 * @author Jeka
 */
public class MethodBreakpointPropertiesPanel extends XBreakpointCustomPropertiesPanel<XBreakpoint<JavaMethodBreakpointProperties>> {
    private CheckBox myWatchEntryCheckBox;
    private CheckBox myWatchExitCheckBox;

    @Override
    @RequiredUIAccess
    public Component getUIComponent() {
        myWatchEntryCheckBox = CheckBox.create(JavaDebuggerLocalize.labelMethodBreakpointPropertiesPanelMethodEntry());
        myWatchExitCheckBox = CheckBox.create(JavaDebuggerLocalize.labelMethodBreakpointPropertiesPanelMethodExit());
        CheckBoxes.keepOneChecked(myWatchEntryCheckBox, myWatchExitCheckBox);

        VerticalLayout layout = VerticalLayout.create();
        layout.add(myWatchEntryCheckBox);
        layout.add(myWatchExitCheckBox);
        return LabeledLayout.create(JavaDebuggerLocalize.labelGroupWatchEvents(), layout);
    }

    @Override
    @RequiredUIAccess
    public void loadFrom(XBreakpoint<JavaMethodBreakpointProperties> breakpoint) {
        myWatchEntryCheckBox.setValue(breakpoint.getProperties().WATCH_ENTRY, false);
        myWatchExitCheckBox.setValue(breakpoint.getProperties().WATCH_EXIT, false);
    }

    @Override
    @RequiredUIAccess
    public void saveTo(XBreakpoint<JavaMethodBreakpointProperties> breakpoint) {
        breakpoint.getProperties().WATCH_ENTRY = myWatchEntryCheckBox.getValueOrError();
        breakpoint.getProperties().WATCH_EXIT = myWatchExitCheckBox.getValueOrError();
    }
}
