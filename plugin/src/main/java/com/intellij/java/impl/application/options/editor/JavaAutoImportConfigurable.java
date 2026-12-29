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

package com.intellij.java.impl.application.options.editor;

import com.intellij.java.impl.codeInsight.JavaProjectCodeInsightSettings;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.localize.ApplicationLocalize;
import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.ProjectConfigurable;
import consulo.configurable.SimpleConfigurableByProperties;
import consulo.disposer.Disposable;
import consulo.java.language.localize.JavaLanguageLocalize;
import consulo.java.localize.JavaLocalize;
import consulo.language.editor.CodeInsightSettings;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.DaemonCodeAnalyzerSettings;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.project.ProjectManager;
import consulo.ui.CheckBox;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.LabeledLayoutStyle;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.LabeledBuilder;
import jakarta.inject.Inject;
import jakarta.inject.Provider;
import org.jspecify.annotations.Nullable;

/**
 * @author anna
 * @since 2008-02-14
 */
@ExtensionImpl
public class JavaAutoImportConfigurable extends SimpleConfigurableByProperties implements ProjectConfigurable, Configurable.NoScroll {
    private enum InsertImportOption {
        INSERT_IMPORTS_ALWAYS(CodeInsightSettings.YES, ApplicationLocalize.comboboxInsertImportsAll()),
        INSERT_IMPORTS_ASK(CodeInsightSettings.ASK, ApplicationLocalize.comboboxInsertImportsAsk()),
        INSERT_IMPORTS_NONE(CodeInsightSettings.NO, ApplicationLocalize.comboboxInsertImportsNone());

        private final int myValue;
        private final LocalizeValue myText;

        InsertImportOption(int value, LocalizeValue text) {
            myValue = value;
            myText = text;
        }

        private static InsertImportOption of(int value) {
            for (InsertImportOption option : values()) {
                if (option.myValue == value) {
                    return option;
                }
            }
            return INSERT_IMPORTS_ASK;
        }
    }

    private final Provider<CodeInsightSettings> myCodeInsightSettings;
    private final Provider<DaemonCodeAnalyzerSettings> myDaemonSettings;
    private final Provider<JavaProjectCodeInsightSettings> myProjectSettings;
    private final ProjectManager myProjectManager;

    private @Nullable ExcludeTable myExcludeTable;

    @Inject
    public JavaAutoImportConfigurable(
        Provider<CodeInsightSettings> codeInsightSettings,
        Provider<DaemonCodeAnalyzerSettings> daemonSettings,
        Provider<JavaProjectCodeInsightSettings> projectSettings,
        ProjectManager projectManager
    ) {
        myCodeInsightSettings = codeInsightSettings;
        myDaemonSettings = daemonSettings;
        myProjectSettings = projectSettings;
        myProjectManager = projectManager;
    }

    @Override
    public String getId() {
        return "editor.preferences.import.java";
    }

    @Override
    public @Nullable String getParentId() {
        return "editor.preferences.import";
    }

    @Override
    public LocalizeValue getDisplayName() {
        return JavaLanguageLocalize.javaLanguageDisplayName();
    }

    @RequiredUIAccess
    public void addExcludePackage(String packageName) {
        ExcludeTable table = myExcludeTable;
        if (table != null) {
            table.addExcludePackage(packageName);
        }
    }

    @RequiredUIAccess
    @Override
    protected Component createLayout(PropertyBuilder propertyBuilder, Disposable uiDisposable) {
        CodeInsightSettings settings = myCodeInsightSettings.get();
        DaemonCodeAnalyzerSettings daemonSettings = myDaemonSettings.get();

        VerticalLayout options = VerticalLayout.create();

        ComboBox<InsertImportOption> importsOnPaste = ComboBox.create(InsertImportOption.values());
        importsOnPaste.setTextRenderer(option -> option == null ? LocalizeValue.empty() : option.myText);
        propertyBuilder.add(
            importsOnPaste,
            () -> InsertImportOption.of(settings.ADD_IMPORTS_ON_PASTE),
            option -> settings.ADD_IMPORTS_ON_PASTE = option.myValue
        );
        options.add(LabeledBuilder.sided(ApplicationLocalize.comboboxPasteInsertImports(), importsOnPaste));

        CheckBox classesPopup = CheckBox.create(JavaLocalize.autoImportPopupClasses());
        propertyBuilder.add(classesPopup, daemonSettings::isImportHintEnabled, daemonSettings::setImportHintEnabled);
        options.add(classesPopup);

        CheckBox membersPopup = CheckBox.create(JavaLocalize.autoImportPopupMembers());
        propertyBuilder.add(
            membersPopup,
            () -> settings.ADD_MEMBER_IMPORTS_ON_THE_FLY,
            value -> settings.ADD_MEMBER_IMPORTS_ON_THE_FLY = value
        );
        options.add(membersPopup);

        CheckBox unambiguousImports = CheckBox.create(ApplicationLocalize.checkboxAddUnambiguousImportsOnTheFly());
        propertyBuilder.add(
            unambiguousImports,
            () -> settings.ADD_UNAMBIGIOUS_IMPORTS_ON_THE_FLY,
            value -> settings.ADD_UNAMBIGIOUS_IMPORTS_ON_THE_FLY = value
        );
        options.add(unambiguousImports);

        CheckBox optimizeImports = CheckBox.create(ApplicationLocalize.checkboxOptimizeImportsOnTheFly());
        propertyBuilder.add(
            optimizeImports,
            () -> settings.OPTIMIZE_IMPORTS_ON_THE_FLY,
            value -> settings.OPTIMIZE_IMPORTS_ON_THE_FLY = value
        );
        options.add(optimizeImports);

        ExcludeTable excludeTable = new ExcludeTable(myProjectSettings.get(), settings);
        myExcludeTable = excludeTable;

        // the table takes the rest of the page
        return DockLayout.create()
            .top(options)
            .center(LabeledLayout.create(
                ApplicationLocalize.excludeFromCompletionGroup(),
                excludeTable.getComponent(),
                LabeledLayoutStyle.NO_INDENT
            ));
    }

    @RequiredUIAccess
    @Override
    protected boolean isModified(LayoutWrapper component) {
        ExcludeTable table = myExcludeTable;
        return super.isModified(component) || table != null && table.isModified();
    }

    @RequiredUIAccess
    @Override
    protected void reset(LayoutWrapper component) {
        super.reset(component);

        ExcludeTable table = myExcludeTable;
        if (table != null) {
            table.reset();
        }
    }

    @RequiredUIAccess
    @Override
    protected void apply(LayoutWrapper component) throws ConfigurationException {
        super.apply(component);

        ExcludeTable table = myExcludeTable;
        if (table != null) {
            table.apply();
        }

        for (Project project : myProjectManager.getOpenProjects()) {
            DaemonCodeAnalyzer.getInstance(project).restart();
        }
    }

    @RequiredUIAccess
    @Override
    protected void disposeUIResources(LayoutWrapper component) {
        super.disposeUIResources(component);

        myExcludeTable = null;
    }
}
