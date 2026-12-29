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
package com.intellij.java.debugger.impl.settings;

import com.intellij.java.debugger.impl.DebuggerUtilsEx;
import com.intellij.java.debugger.impl.classFilter.UnifiedClassFilterEditor;
import com.intellij.java.debugger.impl.ui.JavaDebuggerSupport;
import com.intellij.java.debugger.localize.JavaDebuggerLocalize;
import consulo.configurable.ConfigurationException;
import consulo.configurable.SearchableConfigurable;
import consulo.configurable.SimpleConfigurableByProperties;
import consulo.disposer.Disposable;
import consulo.java.language.localize.JavaLanguageLocalize;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Length;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.VerticalLayout;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

class DebuggerSteppingConfigurable extends SimpleConfigurableByProperties implements SearchableConfigurable {
    private static final String ID = "reference.idesettings.debugger.stepping";

    private static final int VISIBLE_FILTERS = 7;
    private static final Length MIN_FILTERS_HEIGHT = Length.ofFont(16);

    private final Supplier<DebuggerSettings> mySettingsSupplier;

    private @Nullable UnifiedClassFilterEditor myFilterEditor;

    DebuggerSteppingConfigurable(Supplier<DebuggerSettings> settingsSupplier) {
        mySettingsSupplier = settingsSupplier;
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return JavaLanguageLocalize.javaLanguageDisplayName();
    }

    @Override
    public String getHelpTopic() {
        return ID;
    }

    @Override
    @RequiredUIAccess
    protected Component createLayout(PropertyBuilder propertyBuilder, Disposable uiDisposable) {
        DebuggerSettings settings = mySettingsSupplier.get();

        VerticalLayout layout = VerticalLayout.create();

        CheckBox skipSyntheticMethods = CheckBox.create(JavaDebuggerLocalize.labelDebuggerGeneralConfigurableSkipSyntheticMethods());
        layout.add(skipSyntheticMethods);
        propertyBuilder.add(
            skipSyntheticMethods,
            () -> settings.SKIP_SYNTHETIC_METHODS,
            value -> settings.SKIP_SYNTHETIC_METHODS = value
        );

        CheckBox skipConstructors = CheckBox.create(JavaDebuggerLocalize.labelDebuggerGeneralConfigurableSkipConstructors());
        layout.add(skipConstructors);
        propertyBuilder.add(skipConstructors, () -> settings.SKIP_CONSTRUCTORS, value -> settings.SKIP_CONSTRUCTORS = value);

        CheckBox skipClassLoaders = CheckBox.create(JavaDebuggerLocalize.labelDebuggerGeneralConfigurableSkipClassloaders());
        layout.add(skipClassLoaders);
        propertyBuilder.add(skipClassLoaders, () -> settings.SKIP_CLASSLOADERS, value -> settings.SKIP_CLASSLOADERS = value);

        CheckBox skipSimpleGetters = CheckBox.create(JavaDebuggerLocalize.labelDebuggerGeneralConfigurableSkipSimpleGetters());
        layout.add(skipSimpleGetters);
        propertyBuilder.add(skipSimpleGetters, () -> settings.SKIP_GETTERS, value -> settings.SKIP_GETTERS = value);

        CheckBox filtersEnabled = CheckBox.create(JavaDebuggerLocalize.labelDebuggerGeneralConfigurableStepFiltersListHeader());
        layout.add(filtersEnabled);

        UnifiedClassFilterEditor filterEditor =
            new UnifiedClassFilterEditor(JavaDebuggerSupport.getContextProjectForEditorFieldsInDebuggerConfigurables());
        filterEditor.setVisibleRowCount(VISIBLE_FILTERS);
        // the page is scrolled as a whole, the table would have the height of two rows on its own
        DockLayout filterLayout = DockLayout.create(Space.NONE);
        filterLayout.center(filterEditor);
        filterLayout.setMinHeight(MIN_FILTERS_HEIGHT);
        layout.add(filterLayout);
        myFilterEditor = filterEditor;

        propertyBuilder.add(
            filtersEnabled::getValue,
            value -> {
                filtersEnabled.setValue(value);
                filterEditor.setEnabled(value);
            },
            () -> settings.TRACING_FILTERS_ENABLED,
            value -> settings.TRACING_FILTERS_ENABLED = value
        );
        filtersEnabled.addValueListener(event -> filterEditor.setEnabled(filtersEnabled.getValue()));

        return layout;
    }

    @Override
    @RequiredUIAccess
    protected boolean isModified(LayoutWrapper component) {
        UnifiedClassFilterEditor filterEditor = myFilterEditor;
        return super.isModified(component)
            || filterEditor != null
            && !DebuggerUtilsEx.filterEquals(mySettingsSupplier.get().getSteppingFilters(), filterEditor.getFilters());
    }

    @Override
    @RequiredUIAccess
    protected void reset(LayoutWrapper component) {
        UnifiedClassFilterEditor filterEditor = myFilterEditor;
        if (filterEditor != null) {
            filterEditor.setFilters(mySettingsSupplier.get().getSteppingFilters());
        }

        super.reset(component);
    }

    @Override
    @RequiredUIAccess
    protected void apply(LayoutWrapper component) throws ConfigurationException {
        super.apply(component);

        UnifiedClassFilterEditor filterEditor = myFilterEditor;
        if (filterEditor != null) {
            filterEditor.stopEditing();
            mySettingsSupplier.get().setSteppingFilters(filterEditor.getFilters());
        }
    }

    @Override
    @RequiredUIAccess
    protected void disposeUIResources(LayoutWrapper component) {
        super.disposeUIResources(component);

        myFilterEditor = null;
    }
}
