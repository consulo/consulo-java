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
package com.intellij.java.impl.slicer;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.dataContext.DataSink;
import consulo.dataContext.UiDataProvider;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.localize.LocalizeValue;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationRunner;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.ActionLocalize;
import consulo.project.Project;
import consulo.project.ui.wm.ToolWindowManager;
import consulo.project.ui.wm.ToolWindowManagerListener;
import consulo.ui.Component;
import consulo.ui.Tree;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.*;
import consulo.ui.ex.localize.UILocalize;
import consulo.ui.ex.toolWindow.ToolWindow;
import consulo.ui.ex.toolWindow.ToolWindowAnchor;
import consulo.ui.ex.tree.ApplicationTreeExecutorFactory;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.usage.UsageInfo;
import consulo.usage.UsagePreviewPanel;
import consulo.usage.UsagePreviewPanelFactory;
import consulo.usage.UsageViewPresentation;
import consulo.usage.UsageViewSettings;
import consulo.usage.localize.UsageLocalize;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

/**
 * @author cdr
 */
public abstract class SlicePanel implements UiDataProvider, Disposable {
    private final Project myProject;
    private final ToolWindow myToolWindow;
    private final SliceTreeBuilder myBuilder;
    private final Tree<SliceNode> myTree;
    private final ActionToolbar myToolbar;
    private final DockLayout myRootLayout = DockLayout.create();

    private @Nullable Component myCenterComponent;
    private @Nullable UsagePreviewPanel myUsagePreviewPanel;
    private volatile @Nullable SliceNode mySelectedNode;
    private boolean isDisposed;

    @RequiredUIAccess
    public SlicePanel(
        Project project,
        boolean dataFlowToThis,
        SliceNode rootNode,
        boolean splitByLeafExpressions,
        ToolWindow toolWindow
    ) {
        myProject = project;
        myToolWindow = toolWindow;
        myBuilder = new SliceTreeBuilder(project, dataFlowToThis, rootNode, splitByLeafExpressions);

        myTree = Tree.create(
            new SliceTreeModel(),
            Application.get().getInstance(ApplicationTreeExecutorFactory.class).forBackgroundThreadWithReadAction(this)
        );
        Disposer.register(this, myTree.destroyHook());
        myTree.setSpeedSearchConverter(node -> node.getValue() == null ? "" : node.getValue().toString());
        myTree.addSelectListener(event -> treeSelectionChanged());
        myTree.addExpandListener(event -> {
            SliceNode node = event.getValue().getValue();
            if (node != null) {
                node.calculateDupNode();
            }
        });
        DumbAwareAction.create(event -> navigateToSelected(true)).registerCustomShortcutSet(CommonShortcuts.ENTER, myTree, this);

        myToolbar = createToolbar();
        myRootLayout.left(myToolbar.getUIComponent());
        myRootLayout.putUserData(UiDataProvider.KEY, this);

        project.getMessageBus().connect(this).subscribe(ToolWindowManagerListener.class, new ToolWindowManagerListener() {
            private ToolWindowAnchor myAnchor = toolWindow.getAnchor();

            @Override
            public void stateChanged(ToolWindowManager toolWindowManager) {
                if (project.isOpen() && toolWindow.getAnchor() != myAnchor) {
                    myAnchor = myToolWindow.getAnchor();
                    layoutPanel();
                }
            }
        });

        layoutPanel();
        selectFirstNode();
    }

    public Component getUIComponent() {
        return myRootLayout;
    }

    public Component getPreferredFocusedComponent() {
        return myTree;
    }

    @RequiredUIAccess
    private void selectFirstNode() {
        TreeNode<SliceNode> root = myTree.getRootNode();
        if (root == null) {
            return;
        }
        root.findChild(node -> true).thenAcceptAsync(
            first -> { //first there is ony one child
                if (first != null && !isDisposed && myTree.getSelectedNode() == null) {
                    myTree.select(first);
                }
            },
            UIAccess.current()
        );
    }

    @RequiredUIAccess
    private void layoutPanel() {
        UsagePreviewPanel oldPreviewPanel = myUsagePreviewPanel;
        Component oldCenter = myCenterComponent;
        if (oldCenter != null) {
            myRootLayout.remove(oldCenter);
        }

        Component center;
        if (isPreview()) {
            boolean vertical = myToolWindow.getAnchor() == ToolWindowAnchor.LEFT || myToolWindow.getAnchor() == ToolWindowAnchor.RIGHT;
            UsagePreviewPanel previewPanel =
                UsagePreviewPanelFactory.getInstance().createPreviewPanel(myProject, new UsageViewPresentation());
            Disposer.register(this, previewPanel);
            myUsagePreviewPanel = previewPanel;

            UsageViewSettings settings = UsageViewSettings.getInstance();
            TwoComponentSplitLayout splitLayout =
                TwoComponentSplitLayout.create(vertical ? SplitLayoutPosition.VERTICAL : SplitLayoutPosition.HORIZONTAL);
            splitLayout.setProportion(Math.round(settings.getPreviewUsagesSplitterProportion() * 100));
            splitLayout.addSplitProportionChangedListener(
                event -> settings.setPreviewUsagesSplitterProportion(event.getProportion() / 100f)
            );
            splitLayout.setFirstComponent(ScrollableLayout.create(myTree));
            splitLayout.setSecondComponent(previewPanel.getUIComponent());
            center = splitLayout;
        }
        else {
            myUsagePreviewPanel = null;
            center = ScrollableLayout.create(myTree);
        }
        myCenterComponent = center;
        myRootLayout.center(center);

        if (oldPreviewPanel != null) {
            Disposer.dispose(oldPreviewPanel);
        }
        updatePreview();
    }

    @Override
    public void dispose() {
        isDisposed = true;
        myUsagePreviewPanel = null;
    }

    @RequiredUIAccess
    private void treeSelectionChanged() {
        if (isDisposed) {
            return;
        }
        TreeNode<SliceNode> selected = myTree.getSelectedNode();
        mySelectedNode = selected == null ? null : selected.getValue();
        updatePreview();
        if (isAutoScroll()) {
            navigateToSelected(false);
        }
    }

    @RequiredUIAccess
    private void updatePreview() {
        UsagePreviewPanel previewPanel = myUsagePreviewPanel;
        if (previewPanel != null) {
            SliceNode node = mySelectedNode;
            List<UsageInfo> infos = node == null ? null : List.of(node.getValue().getUsageInfo());
            previewPanel.updateLayout(infos);
        }
    }

    @RequiredUIAccess
    private void navigateToSelected(boolean requestFocus) {
        SliceNode node = mySelectedNode;
        if (node == null) {
            return;
        }
        UIAccess uiAccess = UIAccess.current();
        NavigationRunner.navigate(myProject, node, requestFocus).whenCompleteAsync((result, error) -> {
            if (error == null && !isDisposed && node.isValid()) {
                node.getValue().highlightInEditor();
            }
        }, uiAccess);
    }

    @Override
    public void uiDataSnapshot(DataSink sink) {
        SliceNode node = mySelectedNode;
        if (node != null) {
            sink.set(Navigatable.KEY_OF_ARRAY, new Navigatable[]{node});
        }
    }

    @RequiredUIAccess
    private ActionToolbar createToolbar() {
        ActionGroup.Builder actionGroup = ActionGroup.newImmutableBuilder();
        MyRefreshAction refreshAction = new MyRefreshAction();
        refreshAction.registerCustomShortcutSet(
            ActionManager.getInstance().getAction(IdeActions.ACTION_REFRESH).getShortcutSet(),
            myTree,
            this
        );
        actionGroup.add(refreshAction);
        if (isToShowAutoScrollButton()) {
            actionGroup.add(new AutoScrollAction());
        }
        if (isToShowCloseButton()) {
            actionGroup.add(new CloseAction());
        }
        if (isToShowPreviewButton()) {
            actionGroup.add(new PreviewAction());
        }

        if (myBuilder.dataFlowToThis) {
            actionGroup.add(new GroupByLeavesAction(myBuilder));
            actionGroup.add(new CanItBeNullAction(myBuilder));
        }

        ActionToolbar toolbar = ActionToolbarFactory.getInstance()
            .createActionToolbar(ActionPlaces.TYPE_HIERARCHY_VIEW_TOOLBAR, actionGroup.build(), ActionToolbar.Style.VERTICAL);
        toolbar.setTargetUIComponent(myTree);
        return toolbar;
    }

    public boolean isToShowAutoScrollButton() {
        return true;
    }

    public abstract boolean isAutoScroll();

    public abstract void setAutoScroll(boolean autoScroll);

    public boolean isToShowCloseButton() {
        return true;
    }

    public boolean isToShowPreviewButton() {
        return true;
    }

    public abstract boolean isPreview();

    public abstract void setPreview(boolean preview);

    @RequiredUIAccess
    protected void close() {
    }

    private final class SliceTreeModel implements TreeModel<SliceNode> {
        @Override
        @RequiredReadAction
        public void buildChildren(Function<SliceNode, TreeNode<SliceNode>> nodeFactory, @Nullable SliceNode parentValue) {
            SliceNode parent = parentValue == null ? myBuilder.getRootSliceNode() : parentValue;
            for (SliceNode child : myBuilder.getSortedChildren(parent)) {
                SliceNodeText text = child.createText();
                TreeNode<SliceNode> node = nodeFactory.apply(child);
                node.setLeaf(child.isForcedLeaf());
                node.setRenderer((value, presentation) -> text.render(presentation));
            }
        }

        @Override
        @RequiredUIAccess
        public boolean onDoubleClick(Tree<SliceNode> tree, TreeNode<SliceNode> node) {
            navigateToSelected(true);
            return false;
        }
    }

    private final class CloseAction extends CloseTabToolbarAction {
        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            close();
        }
    }

    private final class AutoScrollAction extends DumbAwareToggleAction {
        private AutoScrollAction() {
            super(
                UILocalize.autoscrollToSourceActionName(),
                UILocalize.autoscrollToSourceActionDescription(),
                PlatformIconGroup.generalAutoscrolltosource()
            );
        }

        @Override
        public boolean isSelected(AnActionEvent e) {
            return isAutoScroll();
        }

        @Override
        @RequiredUIAccess
        public void setSelected(AnActionEvent e, boolean state) {
            setAutoScroll(state);
            if (state) {
                navigateToSelected(false);
            }
        }
    }

    private final class PreviewAction extends DumbAwareToggleAction {
        private PreviewAction() {
            super(UsageLocalize.previewUsagesActionText(), LocalizeValue.empty(), PlatformIconGroup.actionsPreviewdetails());
        }

        @Override
        public boolean isSelected(AnActionEvent e) {
            return isPreview();
        }

        @Override
        @RequiredUIAccess
        public void setSelected(AnActionEvent e, boolean state) {
            setPreview(state);
            layoutPanel();
        }
    }

    private final class MyRefreshAction extends DumbAwareAction {
        private MyRefreshAction() {
            super(ActionLocalize.actionRefreshText(), LocalizeValue.empty(), PlatformIconGroup.actionsRefresh());
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            myBuilder.getRootSliceNode().setChanged();
            myTree.refreshAll();
        }
    }
}
