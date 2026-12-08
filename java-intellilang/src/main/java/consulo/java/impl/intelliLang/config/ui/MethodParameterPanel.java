/*
 * Copyright 2006 Sascha Weinreuter
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.java.impl.intelliLang.config.ui;

import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiFormatUtil;
import com.intellij.java.language.util.TreeClassChooser;
import com.intellij.java.language.util.TreeClassChooserFactory;
import consulo.application.AllIcons;
import consulo.application.Application;
import consulo.application.util.function.Computable;
import consulo.dataContext.DataSink;
import consulo.dataContext.UiDataProvider;
import consulo.document.Document;
import consulo.document.event.DocumentAdapter;
import consulo.document.event.DocumentEvent;
import consulo.java.impl.intelliLang.config.MethodParameterInjection;
import consulo.java.impl.intelliLang.util.PsiUtilEx;
import consulo.language.editor.ui.awt.ReferenceEditorWithBrowseButton;
import consulo.language.inject.advanced.ui.AbstractInjectionPanel;
import consulo.language.inject.advanced.ui.AdvancedPanel;
import consulo.language.inject.advanced.ui.LanguagePanel;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiNamedElement;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.details.KeyCode;
import consulo.ui.event.details.KeyStroke;
import consulo.ui.ex.SimpleTextAttributes;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.CustomShortcutSet;
import consulo.ui.ex.awt.BooleanTableCellRenderer;
import consulo.ui.ex.awt.ColumnInfo;
import consulo.ui.ex.awt.dualView.TreeTableView;
import consulo.ui.ex.awt.speedSearch.TreeTableSpeedSearch;
import consulo.ui.ex.awt.tree.ColoredTreeCellRenderer;
import consulo.ui.ex.awt.tree.TreeUtil;
import consulo.ui.ex.awt.tree.table.ListTreeTableModelOnColumns;
import consulo.ui.ex.awt.tree.table.TreeColumnInfo;
import consulo.util.collection.ContainerUtil;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import javax.swing.table.TableCellEditor;
import javax.swing.table.TableCellRenderer;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.*;

public class MethodParameterPanel extends AbstractInjectionPanel<MethodParameterInjection> {

    LanguagePanel myLanguagePanel;  // read by reflection
    AdvancedPanel myAdvancedPanel;

    private JPanel myRoot;
    private JPanel myClassPanel;

    private TreeTableView myParamsTable;

    private final ReferenceEditorWithBrowseButton myClassField;
    private DefaultMutableTreeNode myRootNode;

    private final Map<PsiMethod, MethodParameterInjection.MethodInfo> myData = new HashMap<>();

    @RequiredUIAccess
    public MethodParameterPanel(MethodParameterInjection injection, Project project) {
        super(injection, project);

        myClassField = new ReferenceEditorWithBrowseButton(
            new BrowseClassListener(project),
            project,
            s -> {
                Document document = PsiUtilEx.createDocument(s, project);
                document.addDocumentListener(new DocumentAdapter() {
                    @Override
                    public void documentChanged( DocumentEvent e) {
                        updateParamTree();
                        updateTree();
                    }
                });
                return document;
            },
            ""
        );
        myClassPanel.add(myClassField, BorderLayout.CENTER);
        myParamsTable.getTree().setShowsRootHandles(true);
        myParamsTable.getTree().setCellRenderer(new ColoredTreeCellRenderer() {

            public void customizeCellRenderer(
                JTree tree,
                Object value,
                boolean selected,
                boolean expanded,
                boolean leaf,
                int row,
                boolean hasFocus
            ) {
                Object o = ((DefaultMutableTreeNode) value).getUserObject();
                setIcon(o instanceof PsiMethod ? AllIcons.Nodes.Method : o instanceof PsiParameter ? AllIcons.Nodes.Parameter : null);
                String name;
                if (o instanceof PsiMethod method) {
                    name = PsiFormatUtil.formatMethod(
                        method,
                        PsiSubstitutor.EMPTY,
                        PsiFormatUtil.SHOW_NAME | PsiFormatUtil.SHOW_PARAMETERS,
                        PsiFormatUtil.SHOW_NAME | PsiFormatUtil.SHOW_TYPE
                    );
                }
                else if (o instanceof PsiParameter parameter) {
                    name = PsiFormatUtil.formatVariable(parameter, PsiFormatUtil.SHOW_NAME | PsiFormatUtil.SHOW_TYPE, PsiSubstitutor.EMPTY);
                }
                else {
                    name = null;
                }
                boolean missing = o instanceof PsiElement element && !element.isPhysical();
                if (name != null) {
                    append(name, missing ? SimpleTextAttributes.ERROR_ATTRIBUTES : SimpleTextAttributes.REGULAR_ATTRIBUTES);
                }
            }

        });
        init(injection.copy());
        new TreeTableSpeedSearch(myParamsTable, o -> {
            Object userObject = ((DefaultMutableTreeNode) o.getLastPathComponent()).getUserObject();
            return userObject instanceof PsiNamedElement namedElement ? namedElement.getName() : null;
        });
        new AnAction("Toggle") {
            @Override
            @RequiredUIAccess
            public void actionPerformed( AnActionEvent e) {
                performToggleAction();
            }
        }.registerCustomShortcutSet(new CustomShortcutSet(KeyStroke.pressed(KeyCode.SPACE)), myParamsTable);
    }

    private void performToggleAction() {
        Collection<DefaultMutableTreeNode> selectedInjections = myParamsTable.getSelection();
        boolean enabledExists = false;
        boolean disabledExists = false;
        for (DefaultMutableTreeNode node : selectedInjections) {
            Boolean nodeSelected = isNodeSelected(node);
            if (Boolean.TRUE == nodeSelected) {
                enabledExists = true;
            }
            else if (Boolean.FALSE == nodeSelected) {
                disabledExists = true;
            }
            if (enabledExists && disabledExists) {
                break;
            }
        }
        boolean allEnabled = !enabledExists && disabledExists;
        for (DefaultMutableTreeNode node : selectedInjections) {
            setNodeSelected(node, allEnabled);
        }
        myParamsTable.updateUI();
    }

    @Nullable
    private PsiType getClassType() {
        Document document = myClassField.getEditorTextField().getDocument();
        PsiDocumentManager dm = PsiDocumentManager.getInstance(getProject());
        dm.commitDocument(document);
        PsiFile psiFile = dm.getPsiFile(document);
        if (psiFile == null) {
            return null;
        }
        try {
            return ((PsiTypeCodeFragment) psiFile).getType();
        }
        catch (PsiTypeCodeFragment.TypeSyntaxException e1) {
            return null;
        }
        catch (PsiTypeCodeFragment.NoTypeException e1) {
            return null;
        }
    }

    private void setPsiClass(String name) {
        myClassField.setText(name);
    }

    private void updateParamTree() {
        rebuildTreeModel();
        refreshTreeStructure();
    }

    private void rebuildTreeModel() {
        myData.clear();
        Application.get().runReadAction(() -> {
            PsiType classType = getClassType();
            PsiClass[] classes = classType instanceof PsiClassType ? JavaPsiFacade.getInstance(getProject()).
                findClasses(classType.getCanonicalText(), GlobalSearchScope.allScope(getProject())) : PsiClass.EMPTY_ARRAY;
            if (classes.length == 0) {
                return;
            }
            Set<String> visitedSignatures = new HashSet<>();
            for (PsiClass psiClass : classes) {
                for (PsiMethod method : psiClass.getMethods()) {
                    PsiModifierList modifiers = method.getModifierList();
                    if (modifiers.hasModifierProperty(PsiModifier.PRIVATE) || modifiers.hasModifierProperty(PsiModifier.PACKAGE_LOCAL)) {
                        continue;
                    }
                    if (MethodParameterInjection.isInjectable(
                        method.getReturnType(),
                        method.getProject()) || ContainerUtil.find(method.getParameterList().getParameters(),
                        p -> MethodParameterInjection.isInjectable(p.getType(), p.getProject())
                    ) != null) {
                        MethodParameterInjection.MethodInfo info = MethodParameterInjection.createMethodInfo(method);
                        if (!visitedSignatures.add(info.getMethodSignature())) {
                            continue;
                        }
                        myData.put(method, info);
                    }
                }
            }
        });
    }

    private void refreshTreeStructure() {
        myRootNode.removeAllChildren();
        ArrayList<PsiMethod> methods = new ArrayList<>(myData.keySet());
        Collections.sort(methods, (o1, o2) -> {
            int names = o1.getName().compareTo(o2.getName());
            if (names != 0) {
                return names;
            }
            return o1.getParameterList().getParametersCount() - o2.getParameterList().getParametersCount();
        });
        for (PsiMethod method : methods) {
            PsiParameter[] params = method.getParameterList().getParameters();
            DefaultMutableTreeNode methodNode = new DefaultMutableTreeNode(method, true);
            myRootNode.add(methodNode);
            for ( PsiParameter parameter : params) {
                methodNode.add(new DefaultMutableTreeNode(parameter, false));
            }
        }
        ListTreeTableModelOnColumns tableModel = (ListTreeTableModelOnColumns) myParamsTable.getTableModel();
        tableModel.reload();
        TreeUtil.expandAll(myParamsTable.getTree());
        myParamsTable.revalidate();
    }

    private String getClassName() {
        PsiType type = getClassType();
        if (type == null) {
            return myClassField.getText();
        }
        return type.getCanonicalText();
    }


    protected void apply( MethodParameterInjection other) {
        boolean applyMethods = Application.get().runReadAction((Computable<Boolean>) () -> {
            other.setClassName(getClassName());
            return getClassType() != null;
        });
        if (applyMethods) {
            other.setMethodInfos(ContainerUtil.findAll(myData.values(), MethodParameterInjection.MethodInfo::isEnabled));
        }
    }

    protected void resetImpl() {
        setPsiClass(getOrigInjection().getClassName());

        rebuildTreeModel();
        Map<String, MethodParameterInjection.MethodInfo> map = new HashMap<>();
        for (PsiMethod method : myData.keySet()) {
            MethodParameterInjection.MethodInfo methodInfo = myData.get(method);
            map.put(methodInfo.getMethodSignature(), methodInfo);
        }
        for (MethodParameterInjection.MethodInfo info : getOrigInjection().getMethodInfos()) {
            MethodParameterInjection.MethodInfo curInfo = map.get(info.getMethodSignature());
            if (curInfo != null) {
                System.arraycopy(info.getParamFlags(), 0, curInfo.getParamFlags(), 0, Math.min(info.getParamFlags().length, curInfo.getParamFlags().length));
                curInfo.setReturnFlag(info.isReturnFlag());
            }
            else {
                PsiMethod missingMethod = MethodParameterInjection.makeMethod(getProject(), info.getMethodSignature());
                myData.put(missingMethod, info.copy());
            }
        }
        refreshTreeStructure();
        Enumeration enumeration = myRootNode.children();
        while (enumeration.hasMoreElements()) {
            PsiMethod method = (PsiMethod) ((DefaultMutableTreeNode) enumeration.nextElement()).getUserObject();
            assert myData.containsKey(method);
        }
    }

    public JPanel getComponent() {
        return myRoot;
    }

    private void createUIComponents() {
        myLanguagePanel = new LanguagePanel(getProject(), getOrigInjection());
        myRootNode = new DefaultMutableTreeNode(null, true);
        myParamsTable = new MyView(new ListTreeTableModelOnColumns(myRootNode, createColumnInfos()));
        myAdvancedPanel = new AdvancedPanel(getProject(), getOrigInjection());
    }

    @Nullable
    private Boolean isNodeSelected( DefaultMutableTreeNode o) {
        Object userObject = o.getUserObject();
        if (userObject instanceof PsiMethod method) {
            return MethodParameterInjection.isInjectable(method.getReturnType(), method.getProject()) ? myData.get(method).isReturnFlag() : null;
        }
        else if (userObject instanceof PsiParameter parameter) {
            PsiMethod method = getMethodByNode(o);
            int index = method.getParameterList().getParameterIndex(parameter);
            return MethodParameterInjection.isInjectable(parameter.getType(), method.getProject())
                ? myData.get(method).getParamFlags()[index] : null;
        }
        return null;
    }

    private void setNodeSelected( DefaultMutableTreeNode o, boolean value) {
        Object userObject = o.getUserObject();
        if (userObject instanceof PsiMethod method) {
            myData.get(method).setReturnFlag(value);
        }
        else if (userObject instanceof PsiParameter parameter) {
            PsiMethod method = getMethodByNode(o);
            int index = method.getParameterList().getParameterIndex(parameter);
            myData.get(method).getParamFlags()[index] = value;
        }
    }

    private static PsiMethod getMethodByNode( DefaultMutableTreeNode o) {
        Object userObject = o.getUserObject();
        if (userObject instanceof PsiMethod method) {
            return method;
        }
        return (PsiMethod) ((DefaultMutableTreeNode) o.getParent()).getUserObject();
    }

    private ColumnInfo[] createColumnInfos() {
        return new ColumnInfo[]{
            new ColumnInfo<DefaultMutableTreeNode, Boolean>(" ") { // "" for the first column's name isn't a good idea
                final BooleanTableCellRenderer myRenderer = new BooleanTableCellRenderer();

                public Boolean valueOf(DefaultMutableTreeNode o) {
                    return isNodeSelected(o);
                }

                public int getWidth(JTable table) {
                    return myRenderer.getPreferredSize().width;
                }

                public TableCellEditor getEditor(DefaultMutableTreeNode o) {
                    return new DefaultCellEditor(new JCheckBox());
                }

                public TableCellRenderer getRenderer(DefaultMutableTreeNode o) {
                    myRenderer.setEnabled(isCellEditable(o));
                    return myRenderer;
                }

                public void setValue(DefaultMutableTreeNode o, Boolean value) {
                    setNodeSelected(o, Boolean.TRUE.equals(value));
                }

                public Class<Boolean> getColumnClass() {
                    return Boolean.class;
                }

                public boolean isCellEditable(DefaultMutableTreeNode o) {
                    return valueOf(o) != null;
                }

            }, new TreeColumnInfo("Method/Parameters")
        };
    }

    private class BrowseClassListener implements ActionListener {
        private final Project myProject;

        public BrowseClassListener(Project project) {
            myProject = project;
        }

        public void actionPerformed(ActionEvent e) {
            TreeClassChooserFactory factory = TreeClassChooserFactory.getInstance(myProject);
            TreeClassChooser chooser = factory.createAllProjectScopeChooser("Select Class");
            chooser.showDialog();
            PsiClass psiClass = chooser.getSelected();
            if (psiClass != null) {
                setPsiClass(psiClass.getQualifiedName());
                updateParamTree();
                updateTree();
            }
        }
    }

    private class MyView extends TreeTableView implements UiDataProvider {
        public MyView(ListTreeTableModelOnColumns treeTableModel) {
            super(treeTableModel);
        }

        @Override
        public void uiDataSnapshot(DataSink sink) {
            Collection selection = getSelection();
            if (!selection.isEmpty()) {
                Object o = ((DefaultMutableTreeNode) selection.iterator().next()).getUserObject();
                if (o instanceof PsiElement element) {
                    sink.set(PsiElement.KEY, element);
                }
            }
        }
    }
}
