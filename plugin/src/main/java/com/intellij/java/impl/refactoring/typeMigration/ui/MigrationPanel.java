/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package com.intellij.java.impl.refactoring.typeMigration.ui;

import com.intellij.java.impl.refactoring.typeMigration.TypeMigrationLabeler;
import com.intellij.java.impl.refactoring.typeMigration.TypeMigrationProcessor;
import com.intellij.java.impl.refactoring.typeMigration.usageInfo.TypeMigrationUsageInfo;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiFormatUtil;
import com.intellij.java.language.psi.util.PsiFormatUtilBase;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.HelpManager;
import consulo.application.ReadAction;
import consulo.application.Result;
import consulo.application.progress.ProgressManager;
import consulo.dataContext.DataProvider;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.ide.impl.idea.ui.DuplicateNodeRenderer;
import consulo.language.editor.WriteCommandAction;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.psi.PsiBundle;
import consulo.language.psi.PsiElement;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.psi.util.SymbolPresentationUtil;
import consulo.localize.LocalizeValue;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.ex.SimpleTextAttributes;
import consulo.ui.ex.action.*;
import consulo.ui.ex.awt.*;
import consulo.ui.ex.awt.speedSearch.TreeSpeedSearch;
import consulo.ui.ex.awt.tree.ColoredTreeCellRenderer;
import consulo.ui.ex.awt.tree.SmartExpander;
import consulo.ui.ex.awt.tree.Tree;
import consulo.ui.ex.awt.tree.TreeUtil;
import consulo.ui.ex.content.Content;
import consulo.usage.*;
import consulo.util.dataholder.Key;
import consulo.virtualFileSystem.ReadonlyStatusHandler;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jspecify.annotations.Nullable;
import consulo.ui.ex.awtUnsafe.TargetAWT;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreeModel;
import javax.swing.tree.TreePath;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * @author anna
 */
public class MigrationPanel extends JPanel implements Disposable {
    private static final Key<TypeMigrationUsageInfo[]> MIGRATION_USAGES_KEYS = Key.create("migration.usages");

    private final PsiElement[] myInitialRoots;
    private final TypeMigrationLabeler myLabeler;


    private final MyTree myRootsTree;
    private final Project myProject;
    private Content myContent;
    private final MigrationUsagesPanel myUsagesPanel;
    private final MigrationConflictsPanel myConflictsPanel;

    public MigrationPanel( PsiElement[] roots, TypeMigrationLabeler labeler, Project project, boolean previewUsages) {
        super(new BorderLayout());
        myInitialRoots = roots;
        myLabeler = labeler;
        myProject = project;

        myRootsTree = new MyTree(new DefaultTreeModel(new DefaultMutableTreeNode()));
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
TypeMigrationTreeBuilder builder = new TypeMigrationTreeBuilder(myRootsTree, project);

        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
MigrationRootNode currentRoot = new MigrationRootNode(project, myLabeler, roots, previewUsages);
        builder.setRoot(currentRoot);
        initTree(myRootsTree);
        myRootsTree.getSelectionModel().addTreeSelectionListener(e -> selectionChanged());

        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
Splitter treeSplitter = new Splitter();
        Disposer.register(this, treeSplitter::dispose);
        treeSplitter.setFirstComponent(ScrollPaneFactory.createScrollPane(myRootsTree));


        myUsagesPanel = new MigrationUsagesPanel(myProject);
        treeSplitter.setSecondComponent((JComponent) TargetAWT.to(myUsagesPanel.getUIComponent()));
        Disposer.register(this, myUsagesPanel);

        add(createToolbar(), BorderLayout.SOUTH);

        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
Splitter conflictsSplitter = new Splitter(true, .8f);
        Disposer.register(this, conflictsSplitter::dispose);
        conflictsSplitter.setFirstComponent(treeSplitter);
        myConflictsPanel = new MigrationConflictsPanel(myProject);
        conflictsSplitter.setSecondComponent((JComponent) TargetAWT.to(myConflictsPanel.getUIComponent()));
        add(conflictsSplitter, BorderLayout.CENTER);
        Disposer.register(this, myConflictsPanel);

        builder.addSubtreeToUpdate((DefaultMutableTreeNode) myRootsTree.getModel().getRoot(), () -> SwingUtilities.invokeLater(() -> {
            if (builder.isDisposed()) {
                return;
            }
            myRootsTree.expandPath(new TreePath(myRootsTree.getModel().getRoot()));
            //noinspection UnnecessaryFinalOnLocalVariableOrParameter
Collection<? extends AbstractTreeNode> children = currentRoot.getChildren();
            if (!children.isEmpty()) {
                builder.select(children.iterator().next());
            }
        }));

        Disposer.register(this, builder);
    }

    private void selectionChanged() {
        myConflictsPanel.setToInitialPosition();
        myUsagesPanel.setToInitialPosition();
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
DefaultMutableTreeNode[] migrationNodes = myRootsTree.getSelectedNodes(DefaultMutableTreeNode.class, null);
        if (migrationNodes.length == 0) {
            return;
        }
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
Object userObject = migrationNodes[0].getUserObject();
        if (userObject instanceof MigrationNode migrationNode) {
            //noinspection UnnecessaryFinalOnLocalVariableOrParameter
UsageInfo[] failedUsages = myLabeler.getFailedUsages(migrationNode.getInfo());
            if (failedUsages.length > 0) {
                myConflictsPanel.showUsages(PsiElement.EMPTY_ARRAY, failedUsages);
            }
            //noinspection UnnecessaryFinalOnLocalVariableOrParameter
AbstractTreeNode rootNode = (AbstractTreeNode) migrationNode.getParent();
            if (rootNode instanceof MigrationNode rootMigrationNode) {
                myUsagesPanel.showRootUsages(rootMigrationNode.getInfo(), migrationNode.getInfo(), myLabeler);
            }
        }
    }

    private JComponent createToolbar() {
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
JPanel panel = new JPanel(new GridBagLayout());
        GridBagConstraints gc = new GridBagConstraints(
            GridBagConstraints.RELATIVE, 0, 1, 1, 0, 1, GridBagConstraints.NORTHWEST, GridBagConstraints.NONE,
            JBUI.insets(5, 10, 5, 0), 0, 0
        );
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
JButton performButton = new JButton(RefactoringLocalize.typeMigrationMigrateButtonText().get());
        performButton.addActionListener(new ActionListener() {
            private void expandTree(MigrationNode migrationNode) {
                if (!migrationNode.getInfo().isExcluded() || migrationNode.areChildrenInitialized()) {
                    //do not walk into excluded collapsed nodes: nothing to migrate can be found
                    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
Collection<? extends AbstractTreeNode> nodes = migrationNode.getChildren();
                    for ( AbstractTreeNode node : nodes) {
                        Application.get().runReadAction(() -> expandTree((MigrationNode) node));
                    }
                }
            }

            public void actionPerformed( ActionEvent e) {
                //noinspection UnnecessaryFinalOnLocalVariableOrParameter
Object root = myRootsTree.getModel().getRoot();
                if (root instanceof DefaultMutableTreeNode defaultMutableTreeNode) {
                    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
Object userObject = defaultMutableTreeNode.getUserObject();
                    if (userObject instanceof MigrationRootNode migrationRootNode) {
                        ProgressManager.getInstance().runProcessWithProgressSynchronously(
                            () -> {
                                //noinspection UnnecessaryFinalOnLocalVariableOrParameter
HashSet<VirtualFile> files = new HashSet<>();
                                final TypeMigrationUsageInfo[] usages = ReadAction.compute(() -> {
                                    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
Collection<? extends AbstractTreeNode> children = migrationRootNode.getChildren();
                                    for (AbstractTreeNode child : children) {
                                        expandTree((MigrationNode) child);
                                    }
                                    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
TypeMigrationUsageInfo[] usages1 = myLabeler.getMigratedUsages();
                                    for (TypeMigrationUsageInfo usage : usages1) {
                                        if (!usage.isExcluded()) {
                                            //noinspection UnnecessaryFinalOnLocalVariableOrParameter
PsiElement element = usage.getElement();
                                            if (element != null) {
                                                files.add(element.getContainingFile().getVirtualFile());
                                            }
                                        }
                                    }
                                    return usages1;
                                });

                                Application.get().invokeLater(
                                    () -> {
                                        if (ReadonlyStatusHandler.getInstance(myProject)
                                            .ensureFilesWritable(VirtualFileUtil.toVirtualFileArray(files)).hasReadonlyFiles()) {
                                            return;
                                        }
                                        new WriteCommandAction(myProject) {
                                            protected void run(Result result) throws Throwable {
                                                TypeMigrationProcessor.change(usages, myLabeler, myProject);
                                            }
                                        }.execute();
                                    },
                                    myProject.getDisposed()
                                );
                            },
                            "Type Migration",
                            false,
                            myProject
                        );
                    }
                }
                UsageViewContentManager.getInstance(myProject).closeContent(myContent);
            }
        });
        panel.add(performButton, gc);
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
JButton closeButton = new JButton(CommonLocalize.buttonCancel().get());
        closeButton.addActionListener(e -> UsageViewContentManager.getInstance(myProject).closeContent(myContent));
        panel.add(closeButton, gc);
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
JButton rerunButton = new JButton(RefactoringLocalize.typeMigrationRerunButtonText().get());
        rerunButton.addActionListener(e -> {
            UsageViewContentManager.getInstance(myProject).closeContent(myContent);
            //noinspection UnnecessaryFinalOnLocalVariableOrParameter
TypeMigrationDialog.MultipleElements dialog = new TypeMigrationDialog.MultipleElements(
                myProject,
                myInitialRoots,
                myLabeler.getMigrationRootTypeFunction(),
                myLabeler.getRules()
            );
            dialog.show();
        });
        panel.add(rerunButton, gc);
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
JButton helpButton = new JButton(CommonLocalize.buttonHelp().get());
        helpButton.addActionListener(e -> HelpManager.getInstance().invokeHelp("reference.typeMigrationPreview"));
        gc.weightx = 1;
        panel.add(helpButton, gc);

        return panel;
    }

    private void initTree( Tree tree) {
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
MigrationRootsTreeCellRenderer rootsTreeCellRenderer = new MigrationRootsTreeCellRenderer();
        tree.setCellRenderer(rootsTreeCellRenderer);
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        UIUtil.setLineStyleAngled(tree);

        TreeUtil.installActions(tree);
        TreeUtil.expandAll(tree);
        SmartExpander.installOn(tree);
        EditSourceOnDoubleClickHandler.install(tree);
        new TreeSpeedSearch(tree);
        PopupHandler.installUnknownPopupHandler(tree, createTreePopupActions(), ActionManager.getInstance());
    }

    private ActionGroup createTreePopupActions() {
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
DefaultActionGroup group = new DefaultActionGroup();
        //group.add(new PerformRefactoringAction());
        group.add(new ExcludeAction());
        group.add(new IncludeAction());
        group.addSeparator();
        //noinspection UnnecessaryFinalOnLocalVariableOrParameter
ActionManager actionManager = ActionManager.getInstance();
        group.add(actionManager.getAction(IdeActions.ACTION_EDIT_SOURCE));
        group.add(actionManager.getAction(IdeActions.GROUP_VERSION_CONTROLS));
        return group;
    }

    public void dispose() {
    }

    public void setContent( Content content) {
        myContent = content;
        Disposer.register(content, this);
    }

    private static class MyTree extends Tree implements DataProvider {
        private MyTree( TreeModel treemodel) {
            super(treemodel);
        }

        @Override
        protected void paintComponent( Graphics g) {
            DuplicateNodeRenderer.paintDuplicateNodesBackground(g, this);
            super.paintComponent(g);
        }

        public Object getData( Key dataId) {
            if (PsiElement.KEY == dataId) {
                //noinspection UnnecessaryFinalOnLocalVariableOrParameter
DefaultMutableTreeNode[] selectedNodes = getSelectedNodes(DefaultMutableTreeNode.class, null);
                return selectedNodes.length == 1 && selectedNodes[0].getUserObject() instanceof MigrationNode migrationNode
                    ? migrationNode.getInfo().getElement() : null;
            }
            if (MIGRATION_USAGES_KEYS == dataId) {
                DefaultMutableTreeNode[] selectedNodes = getSelectedNodes(DefaultMutableTreeNode.class, null);
                //noinspection UnnecessaryFinalOnLocalVariableOrParameter
Set<TypeMigrationUsageInfo> usageInfos = new HashSet<>();
                for (DefaultMutableTreeNode selectedNode : selectedNodes) {
                    //noinspection UnnecessaryFinalOnLocalVariableOrParameter
Object userObject = selectedNode.getUserObject();
                    if (userObject instanceof MigrationNode migrationNode) {
                        collectInfos(usageInfos, migrationNode);
                    }
                }
                return usageInfos.toArray(new TypeMigrationUsageInfo[0]);
            }
            return null;
        }

        private static void collectInfos( Set<TypeMigrationUsageInfo> usageInfos, MigrationNode currentNode) {
            usageInfos.add(currentNode.getInfo());
            if (!currentNode.areChildrenInitialized()) {
                return;
            }
            //noinspection UnnecessaryFinalOnLocalVariableOrParameter
Collection<? extends AbstractTreeNode> nodes = currentNode.getChildren();
            for (AbstractTreeNode node : nodes) {
                collectInfos(usageInfos, (MigrationNode) node);
            }
        }
    }

    private class ExcludeAction extends ExcludeIncludeActionBase {
        public ExcludeAction() {
            super(RefactoringLocalize.typeMigrationExcludeActionText());
            registerCustomShortcutSet(CommonShortcuts.getDelete(), myRootsTree);
        }

        protected void processUsage( TypeMigrationUsageInfo usageInfo) {
            usageInfo.setExcluded(true);
        }
    }

    private class IncludeAction extends ExcludeIncludeActionBase {
        public IncludeAction() {
            super(RefactoringLocalize.typeMigrationIncludeActionText());
            registerCustomShortcutSet(CommonShortcuts.INSERT, myRootsTree);
        }

        protected void processUsage( TypeMigrationUsageInfo usageInfo) {
            usageInfo.setExcluded(false);
        }

        @Override
        public void update( AnActionEvent e) {
            Presentation presentation = e.getPresentation();
            presentation.setEnabled(false);
            DefaultMutableTreeNode[] selectedNodes = myRootsTree.getSelectedNodes(DefaultMutableTreeNode.class, null);
            for (DefaultMutableTreeNode node : selectedNodes) {
                Object userObject = node.getUserObject();
                if (!(userObject instanceof MigrationNode)) {
                    return;
                }
                AbstractTreeNode parent = (AbstractTreeNode) ((MigrationNode) userObject).getParent(); //disable include if parent was excluded
                if (parent instanceof MigrationNode parentMigrationNode && parentMigrationNode.getInfo().isExcluded()) {
                    return;
                }
            }
            presentation.setEnabled(true);
        }
    }

    private abstract class ExcludeIncludeActionBase extends AnAction {
        protected abstract void processUsage(TypeMigrationUsageInfo usageInfo);

        ExcludeIncludeActionBase( LocalizeValue text) {
            super(text);
        }

        @Nullable
        private TypeMigrationUsageInfo[] getUsages(AnActionEvent context) {
            return context.getData(MIGRATION_USAGES_KEYS);
        }

        public void update(AnActionEvent e) {
            TreePath[] selectionPaths = myRootsTree.getSelectionPaths();
            e.getPresentation().setEnabled(selectionPaths != null && selectionPaths.length > 0);
        }

        public void actionPerformed(AnActionEvent e) {
            TypeMigrationUsageInfo[] usages = getUsages(e);
            assert usages != null;
            for (TypeMigrationUsageInfo usageInfo : usages) {
                processUsage(usageInfo);
            }
            myRootsTree.repaint();
        }
    }

    private static class MigrationRootsTreeCellRenderer extends ColoredTreeCellRenderer {
        @RequiredReadAction
        public void customizeCellRenderer(
            JTree tree,
            Object value,
            boolean selected,
            boolean expanded,
            boolean leaf,
            int row,
            boolean hasFocus
        ) {
            Object userObject = ((DefaultMutableTreeNode) value).getUserObject();
            if (!(userObject instanceof MigrationNode)) {
                return;
            }
            TypeMigrationUsageInfo usageInfo = ((MigrationNode) userObject).getInfo();
            if (usageInfo != null) {
                PsiElement element = usageInfo.getElement();
                if (element != null) {
                    PsiElement typeElement = null;
                    if (element instanceof PsiVariable variable) {
                        typeElement = variable.getTypeElement();
                    }
                    else if (element instanceof PsiMethod method) {
                        typeElement = method.getReturnTypeElement();
                    }
                    if (typeElement == null) {
                        typeElement = element;
                    }

                    UsagePresentation presentation =
                        UsageInfoToUsageConverter.convert(new PsiElement[]{typeElement}, new UsageInfo(typeElement)).getPresentation();
                    boolean isPrefix = true;  //skip usage position
                    for (TextChunk chunk : presentation.getText()) {
                        if (!isPrefix) {
                            append(chunk.getText(), patchAttrs(usageInfo, chunk.getSimpleAttributesIgnoreBackground()));
                        }
                        isPrefix = false;
                    }
                    setIcon(presentation.getIcon());

                    String location;
                    if (element instanceof PsiMember) {
                        location = SymbolPresentationUtil.getSymbolContainerText(element);
                    }
                    else {
                        PsiMember member = PsiTreeUtil.getParentOfType(element, PsiMember.class);
                        if (member instanceof PsiField field) {
                            location = PsiFormatUtil.formatVariable(
                                field,
                                PsiFormatUtilBase.SHOW_NAME | PsiFormatUtilBase.SHOW_CONTAINING_CLASS | PsiFormatUtilBase.SHOW_FQ_NAME,
                                PsiSubstitutor.EMPTY
                            );
                        }
                        else if (member instanceof PsiMethod method) {
                            location = PsiFormatUtil.formatMethod(
                                method,
                                PsiSubstitutor.EMPTY,
                                PsiFormatUtilBase.SHOW_NAME | PsiFormatUtilBase.SHOW_CONTAINING_CLASS | PsiFormatUtilBase.SHOW_FQ_NAME,
                                PsiFormatUtilBase.SHOW_TYPE
                            );
                        }
                        else if (member instanceof PsiClass psiClass) {
                            location = PsiFormatUtil.formatClass(psiClass, PsiFormatUtilBase.SHOW_NAME | PsiFormatUtilBase.SHOW_FQ_NAME);
                        }
                        else {
                            location = null;
                        }
                        if (location != null) {
                            location = PsiBundle.message("aux.context.display", location);
                        }
                    }
                    if (location != null) {
                        append(location, SimpleTextAttributes.GRAYED_ATTRIBUTES);
                    }
                }
                else {
                    append(UsageViewBundle.message("node.invalid"), SimpleTextAttributes.ERROR_ATTRIBUTES);
                }
            }
        }

        private static SimpleTextAttributes patchAttrs(TypeMigrationUsageInfo usageInfo, SimpleTextAttributes original) {
            if (usageInfo.isExcluded()) {
                original = new SimpleTextAttributes(original.getStyle() | SimpleTextAttributes.STYLE_STRIKEOUT, original.getFgColor(), original.getWaveColor());
            }
            return original;
        }
    }
}
