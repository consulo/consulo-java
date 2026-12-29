/*
 * Copyright 2000-2017 JetBrains s.r.o.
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

import com.intellij.java.debugger.engine.DebuggerUtils;
import com.intellij.java.debugger.engine.evaluation.TextWithImports;
import com.intellij.java.debugger.impl.JavaDebuggerEditorsProvider;
import com.intellij.java.debugger.impl.engine.evaluation.TextWithImportsImpl;
import com.intellij.java.debugger.impl.ui.tree.render.EnumerationChildrenRenderer;
import com.intellij.java.debugger.localize.JavaDebuggerLocalize;
import com.intellij.java.language.JavaLanguage;
import consulo.document.Document;
import consulo.execution.debug.breakpoint.XExpression;
import consulo.execution.debug.evaluation.EvaluationMode;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.editor.ui.EditorBoxStyle;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.ComponentItemRenderer;
import consulo.ui.Length;
import consulo.ui.PseudoComponent;
import consulo.ui.Space;
import consulo.ui.Table;
import consulo.ui.TableItemEditor;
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
import consulo.ui.layout.DockLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The named expressions which are the children of a value.
 */
final class ChildExpressionsTable implements PseudoComponent {
    private static final int NAME_COLUMN_WIDTH = 140;
    private static final int ON_DEMAND_COLUMN_WIDTH = 100;
    private static final int VISIBLE_ROWS = 3;
    private static final Length MIN_HEIGHT = Length.ofFont(11);

    private static final class Row {
        private String myName;
        private TextWithImports myExpression;
        private boolean myOnDemand;
        /**
         * The editor of the expression made last, its document knows the imports too.
         */
        private @Nullable EditorBox myEditorBox;

        private Row(String name, TextWithImports expression, boolean onDemand) {
            myName = name;
            myExpression = expression;
            myOnDemand = onDemand;
        }
    }

    private final Project myProject;
    private final JavaDebuggerEditorsProvider myEditorsProvider;

    private final MutableFlatDataModel<Row> myRows = FlatDataModel.of(List.of());
    private final Table<Row> myTable;
    private final Component myComponent;

    private @Nullable PsiElement myContext;

    @RequiredUIAccess
    ChildExpressionsTable(Project project, JavaDebuggerEditorsProvider editorsProvider) {
        myProject = project;
        myEditorsProvider = editorsProvider;
        myTable = createTable();
        DockLayout layout = DockLayout.create(Space.NONE);
        layout.center(createDecorator());
        layout.setMinHeight(MIN_HEIGHT);
        myComponent = layout;
    }

    @Override
    public Component getComponent() {
        return myComponent;
    }

    @RequiredUIAccess
    private Table<Row> createTable() {
        Table<Row> table = Table.create(myRows);
        table.setVisibleRowCount(VISIBLE_ROWS);
        table.addColumn(JavaDebuggerLocalize.labelCompoundRendererConfigurableTableHeaderName(), (Row row) -> row.myName)
            .setWidth(NAME_COLUMN_WIDTH)
            .setEditor(new TableItemEditor<Row, String>() {
                @Override
                @RequiredUIAccess
                public ValueComponent<String> createComponent(Row row) {
                    return TextBox.create(row.myName);
                }

                @Override
                @RequiredUIAccess
                public void commit(Row row, @Nullable String value) {
                    row.myName = StringUtil.notNullize(value);
                }
            });
        table.addColumn(
                JavaDebuggerLocalize.labelCompoundRendererConfigurableTableHeaderExpression(),
                (Row row) -> row.myExpression.getText()
            )
            .setEditor(new TableItemEditor<Row, String>() {
                @Override
                @RequiredUIAccess
                public ValueComponent<String> createComponent(Row row) {
                    return createExpressionBox(row);
                }

                @Override
                @RequiredUIAccess
                public void commit(Row row, @Nullable String value) {
                    commitExpression(row);
                }
            });
        table.addColumn(JavaDebuggerLocalize.labelCompoundRendererConfigurableTableHeaderOndemand(), (Row row) -> row.myOnDemand)
            .setWidth(ON_DEMAND_COLUMN_WIDTH)
            .setRenderer(ComponentItemRenderer.reusable(
                () -> CheckBox.create(LocalizeValue.empty()),
                (checkBox, item) -> checkBox.setValue(Boolean.TRUE.equals(item.getValue()), false)
            ))
            .setEditor(new TableItemEditor<Row, Boolean>() {
                @Override
                @RequiredUIAccess
                public ValueComponent<Boolean> createComponent(Row row) {
                    return CheckBox.create(LocalizeValue.empty(), row.myOnDemand);
                }

                @Override
                @RequiredUIAccess
                public void commit(Row row, @Nullable Boolean value) {
                    row.myOnDemand = Boolean.TRUE.equals(value);
                }
            });
        return table;
    }

    @RequiredUIAccess
    private Component createDecorator() {
        return ToolbarDecoratorBuilderFactory.getInstance()
            .create(myTable)
            .addOrReplaceAction(new AddAction<Row>() {
                @Override
                @RequiredUIAccess
                protected void doAdd(AnActionEvent e) {
                    myTable.stopEditing();

                    Row row = new Row("", DebuggerUtils.getInstance().createExpressionWithImports(""), false);
                    myRows.add(row);
                    selectRow(row);
                }
            })
            .addOrReplaceAction(new RemoveAction<Row>() {
                @Override
                @RequiredUIAccess
                protected void doRemove(Row row, AnActionEvent e) {
                    myTable.stopEditing();
                    myRows.remove(row);
                }
            })
            .addOrReplaceAction(new UpMoveAction<Row>() {
                @Override
                @RequiredUIAccess
                protected void doUp(Row row, AnActionEvent e) {
                    moveRow(row, -1);
                }
            })
            .addOrReplaceAction(new DownMoveAction<Row>() {
                @Override
                @RequiredUIAccess
                protected void doDown(Row row, AnActionEvent e) {
                    moveRow(row, 1);
                }
            })
            .disableAction(EditAction.class)
            .build();
    }

    @RequiredUIAccess
    private void selectRow(Row row) {
        myTable.select(row);
        myTable.scrollTo(row);
    }

    @RequiredUIAccess
    private void moveRow(Row row, int delta) {
        myTable.stopEditing();

        int newIndex = myRows.indexOf(row) + delta;
        if (newIndex < 0 || newIndex >= myRows.getSize()) {
            return;
        }

        myRows.remove(row);
        myRows.add(row, newIndex);
        selectRow(row);
    }

    @RequiredUIAccess
    private EditorBox createExpressionBox(Row row) {
        PsiElement context = myContext != null && myContext.isValid() ? myContext : null;
        XExpression expression = Objects.requireNonNullElse(
            TextWithImportsImpl.toXExpression(row.myExpression),
            XExpression.EMPTY_EXPRESSION
        );
        Document document = myEditorsProvider.createDocument(myProject, expression, context, EvaluationMode.EXPRESSION);

        EditorBox box = myProject.getApplication().getInstance(EditorBoxBuilderFactory.class)
            .create(myProject)
            .document(document)
            .fileType(Objects.requireNonNullElse(row.myExpression.getFileType(), myEditorsProvider.getFileType()))
            .build();
        box.addStyle(EditorBoxStyle.INPLACE);
        row.myEditorBox = box;
        return box;
    }

    private void commitExpression(Row row) {
        EditorBox box = row.myEditorBox;
        if (box == null) {
            return;
        }

        XExpression oldExpression = TextWithImportsImpl.toXExpression(row.myExpression);
        String languageId = oldExpression == null ? null : oldExpression.getLanguageId();
        if (languageId == null) {
            languageId = myContext == null ? JavaLanguage.INSTANCE.getID() : myContext.getLanguage().getID();
        }

        TextWithImports expression = TextWithImportsImpl.fromXExpression(
            myEditorsProvider.createExpression(myProject, box.getDocument(), languageId, EvaluationMode.EXPRESSION)
        );
        // an expression which is only shown stays as it was saved
        if (expression != null && !expression.equals(row.myExpression)) {
            row.myExpression = expression;
        }
    }

    @RequiredUIAccess
    void setContext(PsiElement context) {
        if (myContext == context) {
            return;
        }

        myContext = context;
        // some tables show the editors all the time
        for (Row row : getRows()) {
            myRows.update(row);
        }
    }

    @RequiredUIAccess
    void setEnabled(boolean enabled) {
        myComponent.setEnabledRecursive(enabled);
    }

    @RequiredUIAccess
    void stopEditing() {
        myTable.stopEditing();
    }

    @RequiredUIAccess
    void setChildren(List<EnumerationChildrenRenderer.ChildInfo> children) {
        List<Row> rows = new ArrayList<>();
        for (EnumerationChildrenRenderer.ChildInfo child : children) {
            rows.add(new Row(StringUtil.notNullize(child.myName), child.myExpression, child.myOnDemand));
        }
        myRows.replaceAll(rows);
    }

    private List<Row> getRows() {
        List<Row> rows = new ArrayList<>(myRows.getSize());
        for (Row row : myRows) {
            rows.add(row);
        }
        return rows;
    }

    /**
     * @return a new list, which does not change when the table is edited further
     */
    List<EnumerationChildrenRenderer.ChildInfo> getChildren() {
        List<EnumerationChildrenRenderer.ChildInfo> children = new ArrayList<>(myRows.getSize());
        for (Row row : myRows) {
            children.add(new EnumerationChildrenRenderer.ChildInfo(row.myName, row.myExpression, row.myOnDemand));
        }
        return children;
    }
}
