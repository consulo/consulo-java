/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package com.intellij.java.debugger.impl.breakpoints;

import com.intellij.java.debugger.impl.InstanceFilter;
import com.intellij.java.debugger.impl.breakpoints.properties.JavaBreakpointProperties;
import com.intellij.java.debugger.impl.ui.breakpoints.EditClassFiltersDialog;
import com.intellij.java.debugger.impl.ui.breakpoints.EditInstanceFiltersDialog;
import com.intellij.java.debugger.localize.JavaDebuggerLocalize;
import com.intellij.java.debugger.ui.classFilter.ClassFilter;
import consulo.execution.debug.breakpoint.XBreakpoint;
import consulo.execution.debug.breakpoint.ui.XBreakpointCustomPropertiesPanel;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.Button;
import consulo.ui.ButtonStyle;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.VerticalLayout;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * @author egor
 */
public class JavaBreakpointFiltersPanel<T extends JavaBreakpointProperties, B extends XBreakpoint<T>> extends XBreakpointCustomPropertiesPanel<B> {
    private static final int FIELD_LENGTH = 20;

    private final Project myProject;

    private final CheckBox myInstanceFiltersCheckBox;
    private final TextBox myInstanceFiltersField;
    private final Button myInstanceFiltersButton;
    private final CheckBox myClassFiltersCheckBox;
    private final TextBox myClassFiltersField;
    private final Button myClassFiltersButton;
    private final CheckBox myPassCountCheckbox;
    private final TextBox myPassCountField;
    private final VerticalLayout myConditionsPanel;

    private ClassFilter[] myClassFilters = ClassFilter.EMPTY_ARRAY;
    private ClassFilter[] myClassExclusionFilters = ClassFilter.EMPTY_ARRAY;
    private InstanceFilter[] myInstanceFilters = InstanceFilter.EMPTY_ARRAY;

    private @Nullable B myBreakpoint;
    private boolean myDisposed;

    @RequiredUIAccess
    public JavaBreakpointFiltersPanel(Project project) {
        myProject = project;

        myInstanceFiltersCheckBox = CheckBox.create(JavaDebuggerLocalize.breakpointPropertiesPanelOptionInstanceFilters());
        myInstanceFiltersField = createField();
        myInstanceFiltersButton = createEditButton(myInstanceFiltersField, this::editInstanceFilters);
        myInstanceFiltersField.addValueListener(event -> {
            reloadInstanceFilters();
            updateInstanceFilterEditor(false);
        });

        myClassFiltersCheckBox = CheckBox.create(JavaDebuggerLocalize.breakpointPropertiesPanelOptionClassFilters());
        myClassFiltersField = createField();
        myClassFiltersButton = createEditButton(myClassFiltersField, this::editClassFilters);
        myClassFiltersField.addValueListener(event -> {
            reloadClassFilters();
            updateClassFilterEditor(false);
        });

        myPassCountCheckbox = CheckBox.create(JavaDebuggerLocalize.breakpointPropertiesPanelOptionPassCount());
        myPassCountField = createField();

        updateOnCheck(myInstanceFiltersCheckBox, myInstanceFiltersField);
        updateOnCheck(myClassFiltersCheckBox, myClassFiltersField);
        updateOnCheck(myPassCountCheckbox, myPassCountField);

        myConditionsPanel = VerticalLayout.create();
        myConditionsPanel.add(myInstanceFiltersCheckBox);
        myConditionsPanel.add(myInstanceFiltersField);
        myConditionsPanel.add(myClassFiltersCheckBox);
        myConditionsPanel.add(myClassFiltersField);
        myConditionsPanel.add(myPassCountCheckbox);
        myConditionsPanel.add(myPassCountField);
    }

    private static TextBox createField() {
        TextBox field = TextBox.create();
        field.setVisibleLength(FIELD_LENGTH);
        return field;
    }

    @RequiredUIAccess
    private static Button createEditButton(TextBox field, @RequiredUIAccess Runnable edit) {
        Button button = Button.create(LocalizeValue.empty(), event -> edit.run());
        button.setIcon(PlatformIconGroup.actionsMorehorizontal());
        button.addStyle(ButtonStyle.INPLACE);
        field.setSuffixComponent(button);
        return button;
    }

    @RequiredUIAccess
    private void updateOnCheck(CheckBox checkBox, TextBox field) {
        checkBox.addValueListener(event -> {
            updateCheckboxes();
            if (checkBox.getValueOrError()) {
                field.focus();
            }
        });
    }

    @RequiredUIAccess
    private void editInstanceFilters() {
        reloadInstanceFilters();
        new EditInstanceFiltersDialog(myProject, myInstanceFilters).showAsync(myInstanceFiltersField).thenAccept(filters -> {
            myInstanceFilters = filters;
            updateInstanceFilterEditor(true);
            saveIfClosed();
        });
    }

    @RequiredUIAccess
    private void editClassFilters() {
        reloadClassFilters();
        // TODO: need to calculate psi class of the breakpoint, to offer only it and its inheritors
        new EditClassFiltersDialog(myProject, null, myClassFilters, myClassExclusionFilters)
            .showAsync(myClassFiltersField)
            .thenAccept(result -> {
                myClassFilters = result.filters();
                myClassExclusionFilters = result.exclusionFilters();
                updateClassFilterEditor(true);
                saveIfClosed();
            });
    }

    /**
     * The popup with this panel closes when the dialog takes the focus, and has saved the old filters by then.
     */
    @RequiredUIAccess
    private void saveIfClosed() {
        if (myDisposed && myBreakpoint != null) {
            saveTo(myBreakpoint);
        }
    }

    @Override
    public void dispose() {
        myDisposed = true;
    }

    @Override
    @RequiredUIAccess
    public Component getUIComponent() {
        return myConditionsPanel;
    }

    @Override
    public boolean isVisibleOnPopup(B breakpoint) {
        JavaBreakpointProperties properties = breakpoint.getProperties();
        return properties != null
            && (properties.isCOUNT_FILTER_ENABLED() || properties.isCLASS_FILTERS_ENABLED() || properties.isINSTANCE_FILTERS_ENABLED());
    }

    @Override
    @RequiredUIAccess
    public void saveTo(B breakpoint) {
        JavaBreakpointProperties properties = breakpoint.getProperties();
        if (properties == null) {
            return;
        }

        // what is not a number is not taken, the old count stays
        int filter = StringUtil.parseInt(StringUtil.defaultIfEmpty(getText(myPassCountField).trim(), "0"), properties.getCOUNT_FILTER());
        boolean changed = properties.setCOUNT_FILTER(Math.max(filter, 0));

        changed = properties.setCOUNT_FILTER_ENABLED(properties.getCOUNT_FILTER() > 0 && myPassCountCheckbox.getValueOrError()) || changed;
        reloadInstanceFilters();
        reloadClassFilters();
        updateInstanceFilterEditor(true);
        updateClassFilterEditor(true);

        changed = properties.setINSTANCE_FILTERS_ENABLED(
            !getText(myInstanceFiltersField).isEmpty() && myInstanceFiltersCheckBox.getValueOrError()
        ) || changed;
        changed = properties.setCLASS_FILTERS_ENABLED(
            !getText(myClassFiltersField).isEmpty() && myClassFiltersCheckBox.getValueOrError()
        ) || changed;
        changed = properties.setClassFilters(myClassFilters) || changed;
        changed = properties.setClassExclusionFilters(myClassExclusionFilters) || changed;
        changed = properties.setInstanceFilters(myInstanceFilters) || changed;
        if (changed) {
            breakpoint.fireBreakpointChanged();
        }
    }

    @Override
    @RequiredUIAccess
    public void loadFrom(B breakpoint) {
        myBreakpoint = breakpoint;
        JavaBreakpointProperties properties = breakpoint.getProperties();
        if (properties != null) {
            myPassCountField.setValue(properties.getCOUNT_FILTER() > 0 ? Integer.toString(properties.getCOUNT_FILTER()) : "", false);
            myPassCountCheckbox.setValue(properties.isCOUNT_FILTER_ENABLED(), false);

            myInstanceFiltersCheckBox.setValue(properties.isINSTANCE_FILTERS_ENABLED(), false);
            myInstanceFilters = properties.getInstanceFilters();
            updateInstanceFilterEditor(true);

            myClassFiltersCheckBox.setValue(properties.isCLASS_FILTERS_ENABLED(), false);
            myClassFilters = properties.getClassFilters();
            myClassExclusionFilters = properties.getClassExclusionFilters();
            updateClassFilterEditor(true);
        }
        updateCheckboxes();
    }

    private static String getText(TextBox field) {
        return StringUtil.notNullize(field.getValue());
    }

    @RequiredUIAccess
    private void updateInstanceFilterEditor(boolean updateText) {
        List<String> filters = new ArrayList<>();
        for (InstanceFilter instanceFilter : myInstanceFilters) {
            if (instanceFilter.isEnabled()) {
                filters.add(Long.toString(instanceFilter.getId()));
            }
        }
        if (updateText) {
            myInstanceFiltersField.setValue(StringUtil.join(filters, " "), false);
        }

        String tipText = concatWithEx(filters, " ", (int) Math.sqrt(myInstanceFilters.length) + 1, "\n");
        myInstanceFiltersField.setToolTipText(LocalizeValue.of(tipText));
    }

    private void reloadClassFilters() {
        String filtersText = getText(myClassFiltersField);

        List<ClassFilter> classFilters = new ArrayList<>();
        List<ClassFilter> exclusionFilters = new ArrayList<>();
        int startFilter = -1;
        for (int i = 0; i <= filtersText.length(); i++) {
            if (i < filtersText.length() && !Character.isWhitespace(filtersText.charAt(i))) {
                if (startFilter == -1) {
                    startFilter = i;
                }
            }
            else {
                if (startFilter >= 0) {
                    if (filtersText.charAt(startFilter) == '-') {
                        exclusionFilters.add(new ClassFilter(filtersText.substring(startFilter + 1, i)));
                    }
                    else {
                        classFilters.add(new ClassFilter(filtersText.substring(startFilter, i)));
                    }
                    startFilter = -1;
                }
            }
        }
        for (ClassFilter classFilter : myClassFilters) {
            if (!classFilter.isEnabled()) {
                classFilters.add(classFilter);
            }
        }
        for (ClassFilter classFilter : myClassExclusionFilters) {
            if (!classFilter.isEnabled()) {
                exclusionFilters.add(classFilter);
            }
        }
        myClassFilters = classFilters.toArray(ClassFilter.EMPTY_ARRAY);
        myClassExclusionFilters = exclusionFilters.toArray(ClassFilter.EMPTY_ARRAY);
    }

    private void reloadInstanceFilters() {
        String filtersText = getText(myInstanceFiltersField);

        List<InstanceFilter> idxs = new ArrayList<>();
        int startNumber = -1;
        for (int i = 0; i <= filtersText.length(); i++) {
            if (i < filtersText.length() && Character.isDigit(filtersText.charAt(i))) {
                if (startNumber == -1) {
                    startNumber = i;
                }
            }
            else {
                if (startNumber >= 0) {
                    idxs.add(InstanceFilter.create(filtersText.substring(startNumber, i)));
                    startNumber = -1;
                }
            }
        }
        for (InstanceFilter instanceFilter : myInstanceFilters) {
            if (!instanceFilter.isEnabled()) {
                idxs.add(instanceFilter);
            }
        }
        myInstanceFilters = idxs.toArray(InstanceFilter.EMPTY_ARRAY);
    }

    @RequiredUIAccess
    private void updateClassFilterEditor(boolean updateText) {
        List<String> filters = new ArrayList<>();
        for (ClassFilter classFilter : myClassFilters) {
            if (classFilter.isEnabled()) {
                filters.add(classFilter.getPattern());
            }
        }
        List<String> excludeFilters = new ArrayList<>();
        for (ClassFilter classFilter : myClassExclusionFilters) {
            if (classFilter.isEnabled()) {
                excludeFilters.add("-" + classFilter.getPattern());
            }
        }
        if (updateText) {
            String editorText = StringUtil.join(filters, " ");
            if (!filters.isEmpty()) {
                editorText += " ";
            }
            editorText += StringUtil.join(excludeFilters, " ");
            myClassFiltersField.setValue(editorText, false);
        }

        int width = (int) Math.sqrt(myClassExclusionFilters.length + myClassFilters.length) + 1;
        String tipText = concatWithEx(filters, " ", width, "\n");
        if (!filters.isEmpty()) {
            tipText += "\n";
        }
        tipText += concatWithEx(excludeFilters, " ", width, "\n");
        myClassFiltersField.setToolTipText(LocalizeValue.of(tipText.trim()));
    }

    /**
     * Joins the strings, every {@code n} of them are separated by {@code nthSeparator}.
     */
    private static String concatWithEx(List<String> strings, String separator, int n, String nthSeparator) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < strings.size(); i++) {
            if (i > 0) {
                result.append(i % n == 0 ? nthSeparator : separator);
            }
            result.append(strings.get(i));
        }
        return result.toString();
    }

    @RequiredUIAccess
    private void updateCheckboxes() {
        boolean instanceFilters = myInstanceFiltersCheckBox.getValueOrError();
        boolean classFilters = myClassFiltersCheckBox.getValueOrError();
        boolean passCount = myPassCountCheckbox.getValueOrError();

        myPassCountCheckbox.setEnabled(!instanceFilters && !classFilters);
        myInstanceFiltersCheckBox.setEnabled(!passCount);
        myClassFiltersCheckBox.setEnabled(!passCount);

        myPassCountField.setEnabled(passCount);
        myInstanceFiltersField.setEnabled(instanceFilters);
        myInstanceFiltersButton.setEnabled(instanceFilters);
        myClassFiltersField.setEnabled(classFilters);
        myClassFiltersButton.setEnabled(classFilters);
    }
}
