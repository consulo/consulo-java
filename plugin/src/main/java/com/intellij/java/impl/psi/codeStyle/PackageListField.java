/*
 * Copyright 2013-2026 consulo.io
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
package com.intellij.java.impl.psi.codeStyle;

import consulo.java.localize.JavaCodeStyleLocalize;
import consulo.language.codeStyle.PackageEntry;
import consulo.language.codeStyle.PackageEntryTable;
import consulo.language.codeStyle.property.CodeStyleField;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.Component;
import consulo.ui.InputBoxBuilder;
import consulo.ui.ListBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.DownMoveAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.RemoveAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilder;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.ex.toolbar.UpMoveAction;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.LabeledLayoutStyle;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Edits a list of packages of the imports. A package is entered as in {@code .editorconfig}.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
public final class PackageListField implements CodeStyleField<PackageEntryTable> {
    /**
     * A row of the list. Blank lines are equal, so the rows are told apart by identity.
     */
    private static final class Row {
        private final PackageEntry myEntry;

        private Row(PackageEntry entry) {
            myEntry = entry;
        }

        private boolean isAllOther() {
            return myEntry.isSpecial() && myEntry != PackageEntry.BLANK_LINE_ENTRY;
        }
    }

    private final Consumer<PackageEntryTable> myOnChange;
    private final MutableFlatDataModel<Row> myRows = FlatDataModel.of(List.of());
    private final ListBox<Row> myListBox;
    private final Component myComponent;

    /**
     * @param isLayout whether the order counts, there are blank lines between the imports then
     */
    @RequiredUIAccess
    public PackageListField(LocalizeValue title, boolean isLayout, Consumer<PackageEntryTable> onChange) {
        myOnChange = onChange;

        myListBox = ListBox.create(myRows);
        myListBox.setVisibleRowCount(isLayout ? 10 : 5);
        myListBox.setRenderer((presentation, item) -> {
            Row row = item.getValue();
            if (row != null) {
                presentation.append(getText(row.myEntry));
            }
        });
        myListBox.addDoubleClickListener(event -> {
            Row row = myListBox.getValue();
            if (row != null) {
                edit(row);
            }
        });

        ToolbarDecoratorBuilder<Row> builder = ToolbarDecoratorBuilderFactory.getInstance()
            .create(myListBox)
            .addOrReplaceAction(new AddAction<Row>() {
                @Override
                @RequiredUIAccess
                protected void doAdd(AnActionEvent e) {
                    enterPackage("", PackageListField.this::insert);
                }
            })
            .addOrReplaceAction(new RemoveAction<Row>() {
                @Override
                @RequiredUIAccess
                protected void doRemove(Row row, AnActionEvent e) {
                    // an import which fits nowhere else has to go somewhere
                    if (!row.isAllOther()) {
                        myRows.remove(row);
                        fireChanged();
                    }
                }
            })
            .addOrReplaceAction(new EditAction<Row>() {
                @Override
                @RequiredUIAccess
                protected void doEdit(Row row, AnActionEvent e) {
                    edit(row);
                }
            });
        if (isLayout) {
            builder.addOrReplaceAction(new UpMoveAction<Row>() {
                    @Override
                    @RequiredUIAccess
                    protected void doUp(Row row, AnActionEvent e) {
                        move(row, -1);
                    }
                })
                .addOrReplaceAction(new DownMoveAction<Row>() {
                    @Override
                    @RequiredUIAccess
                    protected void doDown(Row row, AnActionEvent e) {
                        move(row, 1);
                    }
                })
                .addExtraAction(DumbAwareAction.create(
                    JavaCodeStyleLocalize.actionAddBlankLine(),
                    LocalizeValue.empty(),
                    PlatformIconGroup.actionsSearchnewline(),
                    event -> insert(PackageEntry.BLANK_LINE_ENTRY)
                ));
        }
        else {
            builder.disableAction(UpMoveAction.class).disableAction(DownMoveAction.class);
        }
        myComponent = LabeledLayout.create(title, builder.build(), LabeledLayoutStyle.NO_INDENT);
    }

    private static LocalizeValue getText(PackageEntry entry) {
        if (entry == PackageEntry.BLANK_LINE_ENTRY) {
            return JavaCodeStyleLocalize.importsBlankLine();
        }
        if (entry == PackageEntry.ALL_OTHER_IMPORTS_ENTRY) {
            return JavaCodeStyleLocalize.importsAllOther();
        }
        if (entry == PackageEntry.ALL_OTHER_STATIC_IMPORTS_ENTRY) {
            return JavaCodeStyleLocalize.importsAllOtherStatic();
        }
        if (entry == PackageEntry.ALL_MODULE_IMPORTS) {
            return JavaCodeStyleLocalize.importsAllModules();
        }

        String packages = entry.getPackageName() + ".*";
        if (entry.isStatic()) {
            packages = "static " + packages;
        }
        return entry.isWithSubpackages() ? JavaCodeStyleLocalize.importsWithSubpackages(packages) : LocalizeValue.of(packages);
    }

    @Override
    @RequiredUIAccess
    public Component getComponent() {
        return myComponent;
    }

    @Override
    @RequiredUIAccess
    public void setValue(PackageEntryTable value) {
        if (!value.equals(getValue())) {
            List<Row> rows = new ArrayList<>();
            for (PackageEntry entry : value.getEntries()) {
                rows.add(new Row(entry));
            }
            myRows.replaceAll(rows);
        }
    }

    private PackageEntryTable getValue() {
        List<PackageEntry> entries = new ArrayList<>();
        for (Row row : myRows) {
            entries.add(row.myEntry);
        }
        return JavaImportLayout.of(entries);
    }

    @RequiredUIAccess
    private void edit(Row row) {
        if (!row.myEntry.isSpecial()) {
            enterPackage(JavaImportLayout.toText(row.myEntry), entry -> replace(row, entry));
        }
    }

    @RequiredUIAccess
    private void enterPackage(String text, @RequiredUIAccess Consumer<PackageEntry> onEntered) {
        InputBoxBuilder.text()
            .title(JavaCodeStyleLocalize.titlePackage())
            .text(JavaCodeStyleLocalize.labelPackage())
            .value(text)
            .showAsync(myListBox)
            .whenComplete((entered, error) -> {
                PackageEntry entry = entered == null || entered.isBlank() ? null : JavaImportLayout.parseEntry(entered.trim());
                // the special ones are in the list already
                if (entry != null && !entry.isSpecial()) {
                    onEntered.accept(entry);
                }
            });
    }

    @RequiredUIAccess
    private void insert(PackageEntry entry) {
        Row selected = myListBox.getValue();
        Row row = new Row(entry);
        myRows.add(row, selected == null ? myRows.getSize() : myRows.indexOf(selected) + 1);
        myListBox.setValue(row);
        fireChanged();
    }

    @RequiredUIAccess
    private void replace(Row row, PackageEntry entry) {
        int index = myRows.indexOf(row);
        if (index >= 0) {
            Row changed = new Row(entry);
            myRows.remove(row);
            myRows.add(changed, index);
            myListBox.setValue(changed);
            fireChanged();
        }
    }

    @RequiredUIAccess
    private void move(Row row, int direction) {
        int index = myRows.indexOf(row) + direction;
        if (index >= 0 && index < myRows.getSize()) {
            myRows.remove(row);
            myRows.add(row, index);
            myListBox.setValue(row);
            fireChanged();
        }
    }

    private void fireChanged() {
        myOnChange.accept(getValue());
    }
}
