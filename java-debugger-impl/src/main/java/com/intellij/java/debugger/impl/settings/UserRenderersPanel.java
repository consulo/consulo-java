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
package com.intellij.java.debugger.impl.settings;

import com.intellij.java.debugger.impl.ui.tree.render.CompoundNodeRenderer;
import com.intellij.java.debugger.impl.ui.tree.render.NodeRenderer;
import com.intellij.java.debugger.localize.JavaDebuggerLocalize;
import consulo.disposer.Disposable;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.ComponentItemRenderer;
import consulo.ui.Space;
import consulo.ui.Table;
import consulo.ui.TableItemEditor;
import consulo.ui.TextBox;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.DownMoveAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.RemoveAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.ex.toolbar.UpMoveAction;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.ui.util.LabeledBuilder;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Works on copies of the renderers, the settings get copies of them again on apply.
 */
final class UserRenderersPanel implements Supplier<Component> {
    private static final int LIST_PROPORTION = 30;
    private static final int ENABLED_COLUMN_WIDTH = 40;
    private static final int NAME_LENGTH = 30;

    private static final class Row {
        private final NodeRenderer myRenderer;

        private Row(NodeRenderer renderer) {
            myRenderer = renderer;
        }
    }

    private final class CopyAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private CopyAction() {
            super(
                JavaDebuggerLocalize.buttonCopy(),
                JavaDebuggerLocalize.userRenderersConfigurableButtonDescriptionCopy(),
                PlatformIconGroup.actionsCopy()
            );
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            Row row = myTable.getSelectedItem();
            if (row != null) {
                // the copy has what is typed now
                myRendererPanel.apply();

                NodeRenderer renderer = (NodeRenderer) row.myRenderer.clone();
                renderer.setEnabled(true);
                addRenderer(renderer);
            }
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(myCopyEnabled);
        }
    }

    private final Supplier<NodeRendererSettings> mySettingsSupplier;

    private final MutableFlatDataModel<Row> myRows = FlatDataModel.of(List.of());
    private final Table<Row> myTable;
    private final TextBox myNameBox;
    private final Component myNameComponent;
    private final CompoundRendererConfigurable myRendererPanel;
    private final Component myComponent;

    private @Nullable Row myCurrentRow;
    private volatile boolean myCopyEnabled;

    @RequiredUIAccess
    UserRenderersPanel(Supplier<NodeRendererSettings> settingsSupplier, Disposable uiDisposable) {
        mySettingsSupplier = settingsSupplier;
        myRendererPanel = new CompoundRendererConfigurable(uiDisposable);

        myTable = createTable();

        myNameBox = TextBox.create().withVisibleLength(NAME_LENGTH);
        myNameBox.addValueListener(event -> {
            Row row = myCurrentRow;
            if (row != null) {
                row.myRenderer.setName(StringUtil.notNullize(myNameBox.getValue()));
                myRows.update(row);
            }
        });
        myNameComponent = LabeledBuilder.sided(JavaDebuggerLocalize.labelUserRenderersConfigurableRendererName(), myNameBox);
        myNameComponent.setVisible(false);

        VerticalLayout details = VerticalLayout.create();
        details.add(myNameComponent);
        details.add(myRendererPanel.getComponent());
        details.paddingBuilder().leftSet(Space.MEDIUM).apply();

        TwoComponentSplitLayout layout = TwoComponentSplitLayout.create(SplitLayoutPosition.HORIZONTAL);
        layout.setFirstComponent(createDecorator());
        layout.setSecondComponent(ScrollableLayout.create(details));
        layout.setProportion(LIST_PROPORTION);
        myComponent = layout;
    }

    @Override
    public Component get() {
        return myComponent;
    }

    @RequiredUIAccess
    private Table<Row> createTable() {
        Table<Row> table = Table.create(myRows);
        table.setShowHeader(false);
        table.setAllowMultipleSelect(true);
        table.addColumn(LocalizeValue.empty(), (Row row) -> row.myRenderer.isEnabled())
            .setWidth(ENABLED_COLUMN_WIDTH)
            .setResizable(false)
            .setRenderer(ComponentItemRenderer.reusable(
                () -> CheckBox.create(LocalizeValue.empty()),
                (checkBox, item) -> checkBox.setValue(Boolean.TRUE.equals(item.getValue()), false)
            ))
            .setEditor(new TableItemEditor<Row, Boolean>() {
                @Override
                @RequiredUIAccess
                public ValueComponent<Boolean> createComponent(Row row) {
                    return CheckBox.create(LocalizeValue.empty(), row.myRenderer.isEnabled());
                }

                @Override
                @RequiredUIAccess
                public void commit(Row row, @Nullable Boolean value) {
                    row.myRenderer.setEnabled(Boolean.TRUE.equals(value));
                }
            });
        table.addColumn(LocalizeValue.empty(), (Row row) -> StringUtil.notNullize(row.myRenderer.getName()));
        table.addSelectListener(event -> updateCurrentRow(event.getValues()));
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
                    NodeRenderer renderer = (NodeRenderer) mySettingsSupplier.get().createRenderer(CompoundNodeRenderer.UNIQUE_ID);
                    renderer.setEnabled(true);
                    addRenderer(renderer);
                    myNameBox.focus();
                }
            })
            .addOrReplaceAction(new RemoveAction<Row>() {
                @Override
                @RequiredUIAccess
                protected void doRemove(Row row, AnActionEvent e) {
                    removeRows(getSelectedValues(e));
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
            .addExtraAction(new CopyAction())
            .build();
    }

    @RequiredUIAccess
    void addRenderer(NodeRenderer renderer) {
        Row row = new Row(renderer);
        myRows.add(row);
        selectRow(row);
    }

    @RequiredUIAccess
    private void selectRow(Row row) {
        myTable.selectItems(List.of(row));
        myTable.scrollTo(row);
        updateCurrentRow(List.of(row));
    }

    @RequiredUIAccess
    private void removeRows(List<Row> rows) {
        if (rows.isEmpty()) {
            return;
        }

        int index = myRows.indexOf(rows.getFirst());
        for (Row row : List.copyOf(rows)) {
            myRows.remove(row);
        }

        if (myRows.getSize() > 0) {
            selectRow(myRows.get(Math.clamp(index, 0, myRows.getSize() - 1)));
        }
        else {
            updateCurrentRow(List.of());
        }
    }

    @RequiredUIAccess
    private void moveRow(Row row, int delta) {
        int newIndex = myRows.indexOf(row) + delta;
        if (newIndex < 0 || newIndex >= myRows.getSize()) {
            return;
        }

        myRows.remove(row);
        myRows.add(row, newIndex);
        selectRow(row);
    }

    @RequiredUIAccess
    private void updateCurrentRow(List<Row> selectedRows) {
        myCopyEnabled = !selectedRows.isEmpty();

        // nothing is shown for several renderers
        Row row = selectedRows.size() == 1 ? selectedRows.getFirst() : null;
        if (myCurrentRow == row) {
            return;
        }

        myRendererPanel.apply();

        myCurrentRow = row;
        myNameBox.setValue(row == null ? "" : StringUtil.notNullize(row.myRenderer.getName()), false);
        myNameComponent.setVisible(row != null);
        myRendererPanel.setRenderer(row == null ? null : row.myRenderer);
    }

    /**
     * @return copies, as the renderers of the page are changed while it is edited
     */
    private List<NodeRenderer> copyRenderers() {
        List<NodeRenderer> renderers = new ArrayList<>(myRows.getSize());
        for (Row row : myRows) {
            renderers.add((NodeRenderer) row.myRenderer.clone());
        }
        return renderers;
    }

    @RequiredUIAccess
    boolean isModified(NodeRendererSettings settings) {
        if (myRendererPanel.isModified()) {
            return true;
        }

        RendererConfiguration savedConfiguration = settings.getCustomRenderers();
        if (myRows.getSize() != savedConfiguration.getRendererCount()) {
            return true;
        }

        RendererConfiguration configuration = new RendererConfiguration(settings);
        configuration.setRenderers(copyRenderers());
        return !configuration.equals(savedConfiguration);
    }

    @RequiredUIAccess
    void apply(NodeRendererSettings settings) {
        myTable.stopEditing();
        myRendererPanel.apply();
        settings.getCustomRenderers().setRenderers(copyRenderers());

        settings.fireRenderersChanged();
    }

    @RequiredUIAccess
    void reset(NodeRendererSettings settings) {
        List<Row> rows = new ArrayList<>();
        settings.getCustomRenderers().iterateRenderers(renderer -> {
            rows.add(new Row((NodeRenderer) renderer.clone()));
            return true;
        });
        myRows.replaceAll(rows);

        if (rows.isEmpty()) {
            updateCurrentRow(List.of());
        }
        else {
            selectRow(rows.getFirst());
        }
    }
}
