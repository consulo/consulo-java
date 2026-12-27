/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
import consulo.application.localize.ApplicationLocalize;
import consulo.java.localize.JavaLocalize;
import consulo.language.editor.CodeInsightSettings;
import consulo.localize.LocalizeValue;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.InputBoxBuilder;
import consulo.ui.InputProblem;
import consulo.ui.PseudoComponent;
import consulo.ui.Table;
import consulo.ui.TableItemEditor;
import consulo.ui.TextAttribute;
import consulo.ui.TextBox;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.DownMoveAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.RemoveAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.ex.toolbar.UpMoveAction;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.util.collection.ArrayUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Names which are neither imported nor completed, each of them for the project or for all projects.
 */
class ExcludeTable implements PseudoComponent {
    private static final Pattern ourPackagePattern = Pattern.compile("([\\w*]+\\.)*[\\w*]+");

    private static final int SCOPE_COLUMN_WIDTH = 120;

    private enum ExclusionScope {
        PROJECT(JavaLocalize.autoImportExcludedScopeProject()),
        IDE(JavaLocalize.autoImportExcludedScopeIde());

        private final LocalizeValue myText;

        ExclusionScope(LocalizeValue text) {
            myText = text;
        }
    }

    private static class Item {
        private String myName;
        private ExclusionScope myScope;

        private Item(String name, ExclusionScope scope) {
            myName = name;
            myScope = scope;
        }
    }

    private final JavaProjectCodeInsightSettings myProjectSettings;
    private final CodeInsightSettings mySettings;

    private final MutableFlatDataModel<Item> myItems = FlatDataModel.of(List.of());
    private final Table<Item> myTable;
    private final Component myComponent;

    @RequiredUIAccess
    ExcludeTable(JavaProjectCodeInsightSettings projectSettings, CodeInsightSettings settings) {
        myProjectSettings = projectSettings;
        mySettings = settings;

        myTable = Table.create(myItems);
        myTable.addColumn(JavaLocalize.autoImportExcludedNameColumn(), (Item item) -> item.myName)
            .setRenderer((presentation, item) -> {
                String name = item.getValue();
                if (name != null) {
                    presentation.append(name, isValid(name) ? TextAttribute.REGULAR : TextAttribute.ERROR);
                }
            })
            .setEditor(new NameEditor());
        myTable.addColumn(JavaLocalize.autoImportExcludedScopeColumn(), (Item item) -> item.myScope)
            .setWidth(SCOPE_COLUMN_WIDTH)
            .setRenderer((presentation, item) -> {
                ExclusionScope scope = item.getValue();
                if (scope != null) {
                    presentation.append(scope.myText);
                }
            })
            .setEditor(new ScopeEditor());

        myComponent = ToolbarDecoratorBuilderFactory.getInstance()
            .create(myTable)
            .addOrReplaceAction(new AddAction<Item>() {
                @Override
                @RequiredUIAccess
                protected void doAdd(AnActionEvent e) {
                    enterName();
                }
            })
            .addOrReplaceAction(new RemoveAction<Item>() {
                @Override
                @RequiredUIAccess
                protected void doRemove(Item item, AnActionEvent e) {
                    myItems.remove(item);
                }
            })
            .disableAction(EditAction.class)
            .disableAction(UpMoveAction.class)
            .disableAction(DownMoveAction.class)
            .build();
    }

    private static boolean isValid(String name) {
        return ourPackagePattern.matcher(name).matches();
    }

    @Override
    @RequiredUIAccess
    public Component getComponent() {
        return myComponent;
    }

    @RequiredUIAccess
    private void enterName() {
        InputBoxBuilder.text()
            .title(ApplicationLocalize.excludeFromCompletionTitle())
            .text(ApplicationLocalize.excludeFromCompletionPrompt())
            .validator(name -> isValid(name.trim()) ? null : InputProblem.error(JavaLocalize.autoImportExcludedNameInvalid(name)))
            .showAsync(myTable)
            .whenComplete((name, error) -> {
                if (name != null && !name.isBlank()) {
                    addExcludePackage(name.trim());
                }
            });
    }

    @RequiredUIAccess
    void addExcludePackage(String name) {
        int index = 0;
        while (index < myItems.getSize() && myItems.get(index).myName.compareTo(name) <= 0) {
            index++;
        }

        Item item = new Item(name, ExclusionScope.IDE);
        myItems.add(item, index);
        myTable.select(item);
        myTable.scrollTo(item);
    }

    @RequiredUIAccess
    void reset() {
        List<Item> items = new ArrayList<>();
        for (String name : mySettings.EXCLUDED_PACKAGES) {
            items.add(new Item(name, ExclusionScope.IDE));
        }
        for (String name : myProjectSettings.excludedNames) {
            items.add(new Item(name, ExclusionScope.PROJECT));
        }
        items.sort(Comparator.comparing(item -> item.myName));
        myItems.replaceAll(items);
    }

    void apply() {
        mySettings.EXCLUDED_PACKAGES = ArrayUtil.toStringArray(getExcludedNames(ExclusionScope.IDE));
        myProjectSettings.excludedNames = getExcludedNames(ExclusionScope.PROJECT);
    }

    boolean isModified() {
        return !getExcludedNames(ExclusionScope.IDE).equals(sorted(Arrays.asList(mySettings.EXCLUDED_PACKAGES)))
            || !getExcludedNames(ExclusionScope.PROJECT).equals(sorted(myProjectSettings.excludedNames));
    }

    private List<String> getExcludedNames(ExclusionScope scope) {
        List<String> names = new ArrayList<>();
        for (Item item : myItems) {
            if (item.myScope == scope && !item.myName.isEmpty()) {
                names.add(item.myName);
            }
        }
        return sorted(names);
    }

    private static List<String> sorted(List<String> names) {
        List<String> result = new ArrayList<>(names);
        Collections.sort(result);
        return result;
    }

    private static class NameEditor implements TableItemEditor<Item, String> {
        @Override
        @RequiredUIAccess
        public ValueComponent<String> createComponent(Item item) {
            return TextBox.create(item.myName);
        }

        @Override
        @RequiredUIAccess
        public void commit(Item item, @Nullable String value) {
            item.myName = value == null ? "" : value.trim();
        }
    }

    private static class ScopeEditor implements TableItemEditor<Item, ExclusionScope> {
        @Override
        @RequiredUIAccess
        public ValueComponent<ExclusionScope> createComponent(Item item) {
            ComboBox<ExclusionScope> comboBox = ComboBox.create(ExclusionScope.values());
            comboBox.setTextRenderer(scope -> scope == null ? LocalizeValue.empty() : scope.myText);
            comboBox.setValue(item.myScope, false);
            return comboBox;
        }

        @Override
        @RequiredUIAccess
        public void commit(Item item, @Nullable ExclusionScope value) {
            if (value != null) {
                item.myScope = value;
            }
        }
    }
}
