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
import com.intellij.java.debugger.engine.evaluation.CodeFragmentKind;
import com.intellij.java.debugger.engine.evaluation.TextWithImports;
import com.intellij.java.debugger.impl.DebuggerUtilsEx;
import com.intellij.java.debugger.impl.DebuggerUtilsImpl;
import com.intellij.java.debugger.impl.JavaDebuggerEditorsProvider;
import com.intellij.java.debugger.impl.engine.JVMNameUtil;
import com.intellij.java.debugger.impl.engine.evaluation.TextWithImportsImpl;
import com.intellij.java.debugger.impl.ui.JavaDebuggerSupport;
import com.intellij.java.debugger.impl.ui.tree.render.ChildrenRenderer;
import com.intellij.java.debugger.impl.ui.tree.render.CompoundTypeRenderer;
import com.intellij.java.debugger.impl.ui.tree.render.EnumerationChildrenRenderer;
import com.intellij.java.debugger.impl.ui.tree.render.ExpressionChildrenRenderer;
import com.intellij.java.debugger.impl.ui.tree.render.LabelRenderer;
import com.intellij.java.debugger.impl.ui.tree.render.NodeRenderer;
import com.intellij.java.debugger.localize.JavaDebuggerLocalize;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.impl.psi.impl.source.PsiTypeCodeFragmentImpl;
import com.intellij.java.language.psi.JavaCodeFragment;
import com.intellij.java.language.psi.PsiClass;
import consulo.application.concurrent.coroutine.CurrentUICoroutineContext;
import consulo.application.concurrent.coroutine.DisposableCoroutineScope;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.execution.debug.breakpoint.XExpression;
import consulo.execution.debug.ui.XDebuggerExpressionEditor;
import consulo.execution.debug.ui.XDebuggerExpressionEditorFactory;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.ModalityState;
import consulo.ui.PseudoComponent;
import consulo.ui.RadioGroup;
import consulo.ui.Space;
import consulo.ui.UIAccess;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.ActionToolbarFactory;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * The type a renderer is for, what it shows for a value of the type, and what is shown when the value is expanded.
 */
class CompoundRendererConfigurable implements PseudoComponent {
    private static final int CONTEXT_DELAY = 300;

    private enum LabelKind {
        DEFAULT,
        EXPRESSION
    }

    private enum ChildrenKind {
        DEFAULT,
        EXPRESSION,
        LIST
    }

    private final Project myProject;
    private final Disposable myUIDisposable;
    private final JavaDebuggerEditorsProvider myEditorsProvider = new JavaDebuggerEditorsProvider();

    private final EditorBox myClassNameBox;

    private final CheckBox myShowTypeBox;
    private final RadioGroup<LabelKind> myLabelKind = RadioGroup.create();
    private final XDebuggerExpressionEditor myLabelEditor;
    private final CheckBox myOnDemandBox;

    private final RadioGroup<ChildrenKind> myChildrenKind = RadioGroup.create();
    private final XDebuggerExpressionEditor myChildrenEditor;
    private final Label myExpandableLabel;
    private final XDebuggerExpressionEditor myExpandableEditor;
    private final ChildExpressionsTable myChildrenTable;
    private final CheckBox myAppendDefaultChildrenBox;

    private final Component myComponent;

    private @Nullable CompoundTypeRenderer myRenderer;
    /**
     * The renderer as it was shown or applied the last time.
     */
    private @Nullable CompoundTypeRenderer myOriginalRenderer;

    private @Nullable Future<?> myScheduledContextUpdate;
    private int myContextRequest;

    @RequiredUIAccess
    CompoundRendererConfigurable(Disposable uiDisposable) {
        myProject = JavaDebuggerSupport.getContextProjectForEditorFieldsInDebuggerConfigurables();
        myUIDisposable = uiDisposable;
        Disposer.register(uiDisposable, this::cancelScheduledContextUpdate);

        myClassNameBox = createClassNameBox();
        myClassNameBox.addValueListener(event -> scheduleContextUpdate());

        myShowTypeBox = CheckBox.create(JavaDebuggerLocalize.labelCompoundRendererConfigurableShowType());
        myLabelEditor = createExpressionEditor("ClassLabelExpression");
        myOnDemandBox = CheckBox.create(JavaDebuggerLocalize.labelCompoundRendererConfigurableOndemand());

        myChildrenEditor = createExpressionEditor("ClassChildrenExpression");
        myExpandableLabel = Label.create(JavaDebuggerLocalize.labelCompoundRendererConfigurableTestCanExpand());
        myExpandableEditor = createExpressionEditor("ClassChildrenExpression");
        myChildrenTable = new ChildExpressionsTable(myProject, myEditorsProvider);
        myAppendDefaultChildrenBox = CheckBox.create(JavaDebuggerLocalize.labelCompoundRendererConfigurableAppendDefaultChildren());

        VerticalLayout layout = VerticalLayout.create();
        layout.add(createClassNameLayout());
        layout.add(LabeledLayout.create(JavaDebuggerLocalize.labelCompoundRendererConfigurableWhenRendering(), createLabelLayout()));
        layout.add(LabeledLayout.create(JavaDebuggerLocalize.labelCompoundRendererConfigurableWhenExpanding(), createChildrenLayout()));
        layout.setVisible(false);
        myComponent = layout;

        myLabelKind.addValueListener(kind -> updateEnabledState());
        myChildrenKind.addValueListener(kind -> updateEnabledState());
    }

    @Override
    public Component getComponent() {
        return myComponent;
    }

    @RequiredUIAccess
    private Component createClassNameLayout() {
        Label label = Label.create(JavaDebuggerLocalize.labelCompoundRendererConfigurableApplyTo());
        label.setTarget(myClassNameBox);

        VerticalLayout layout = VerticalLayout.create(Space.SMALL);
        layout.add(label);
        layout.add(fillWidth(myClassNameBox));
        return layout;
    }

    /**
     * An editor on its own is only as wide as its text on some of the frontends.
     */
    @RequiredUIAccess
    private static Component fillWidth(Component editor) {
        return DockLayout.create(Space.NONE).center(editor);
    }

    @RequiredUIAccess
    private Component createLabelLayout() {
        VerticalLayout expressionLayout = VerticalLayout.create();
        expressionLayout.add(fillWidth(myLabelEditor.getUIComponent()));
        expressionLayout.add(myOnDemandBox);
        expressionLayout.paddingBuilder().leftSet(Space.X_LARGE).apply();

        VerticalLayout layout = VerticalLayout.create();
        layout.add(myShowTypeBox);
        layout.add(myLabelKind.newButton(
            JavaDebuggerLocalize.labelCompoundRendererConfigurableUseDefaultRenderer(),
            LabelKind.DEFAULT
        ));
        layout.add(myLabelKind.newButton(JavaDebuggerLocalize.labelCompoundRendererConfigurableUseExpression(), LabelKind.EXPRESSION));
        layout.add(expressionLayout);
        return layout;
    }

    @RequiredUIAccess
    private Component createChildrenLayout() {
        VerticalLayout expressionLayout = VerticalLayout.create();
        expressionLayout.add(fillWidth(myChildrenEditor.getUIComponent()));
        expressionLayout.add(myExpandableLabel);
        expressionLayout.add(fillWidth(myExpandableEditor.getUIComponent()));
        expressionLayout.paddingBuilder().leftSet(Space.X_LARGE).apply();

        VerticalLayout listLayout = VerticalLayout.create();
        listLayout.add(myChildrenTable.getComponent());
        listLayout.add(myAppendDefaultChildrenBox);
        listLayout.paddingBuilder().leftSet(Space.X_LARGE).apply();

        VerticalLayout layout = VerticalLayout.create();
        layout.add(myChildrenKind.newButton(
            JavaDebuggerLocalize.labelCompoundRendererConfigurableUseDefaultRenderer(),
            ChildrenKind.DEFAULT
        ));
        layout.add(myChildrenKind.newButton(
            JavaDebuggerLocalize.labelCompoundRendererConfigurableUseExpression(),
            ChildrenKind.EXPRESSION
        ));
        layout.add(expressionLayout);
        layout.add(myChildrenKind.newButton(
            JavaDebuggerLocalize.labelCompoundRendererConfigurableUseExpressionList(),
            ChildrenKind.LIST
        ));
        layout.add(listLayout);
        return layout;
    }

    @RequiredUIAccess
    private XDebuggerExpressionEditor createExpressionEditor(String historyId) {
        return myProject.getInstance(XDebuggerExpressionEditorFactory.class)
            .create(myEditorsProvider, historyId, null, XExpression.EMPTY_EXPRESSION, false, false, true);
    }

    /**
     * A box for the name of a type, which can be a primitive one or an array as well.
     */
    @RequiredUIAccess
    private EditorBox createClassNameBox() {
        EditorBox box = myProject.getApplication().getInstance(EditorBoxBuilderFactory.class).create(myProject).build();
        if (myProject.isDefault()) {
            return box;
        }

        DisposableCoroutineScope.launchAsync(
            CurrentUICoroutineContext.of(myProject.coroutineContext()),
            myUIDisposable,
            () -> Coroutine
                .first(ReadLock.<Object, @Nullable Document>apply(ignored -> createTypeDocument(myProject)))
                .then(UIAction.<@Nullable Document, Object>apply(document -> {
                    if (document != null) {
                        String text = StringUtil.notNullize(box.getValue());
                        box.setDocument(document, JavaFileType.INSTANCE);
                        box.setValue(text, false);
                    }
                    return null;
                }))
        );

        // the chooser is a dialog of the old ui
        if (!myProject.getApplication().isUnifiedApplication()) {
            ActionGroup actions = ActionGroup.newImmutableBuilder()
                .add(DumbAwareAction.create(
                    JavaDebuggerLocalize.titleCompoundRendererConfigurableChooseRendererReferenceType(),
                    LocalizeValue.empty(),
                    PlatformIconGroup.nodesClass(),
                    e -> chooseClass(box)
                ))
                .build();
            ActionToolbar toolbar = ActionToolbarFactory.getInstance()
                .createActionToolbar("CompoundRendererConfigurable", actions, ActionToolbar.Style.INPLACE);
            toolbar.setTargetUIComponent(box);
            toolbar.updateActionsAsync();
            box.setSuffixComponent(toolbar.getUIComponent());
        }
        return box;
    }

    private static @Nullable Document createTypeDocument(Project project) {
        JavaCodeFragment fragment = new PsiTypeCodeFragmentImpl(project, true, "fragment.java", "", 0, null) {
            @Override
            public boolean importClass(PsiClass aClass) {
                return false;
            }
        };
        fragment.setVisibilityChecker(JavaCodeFragment.VisibilityChecker.EVERYTHING_VISIBLE);
        return PsiDocumentManager.getInstance(project).getDocument(fragment);
    }

    @RequiredUIAccess
    private void chooseClass(EditorBox box) {
        PsiClass psiClass = DebuggerUtils.getInstance().chooseClassDialog(
            JavaDebuggerLocalize.titleCompoundRendererConfigurableChooseRendererReferenceType().get(),
            myProject
        );
        String className = psiClass == null ? null : JVMNameUtil.getNonAnonymousClassName(psiClass);
        if (className != null) {
            box.setValue(className);
        }
    }

    private String getClassName() {
        return StringUtil.notNullize(myClassNameBox.getValue());
    }

    private void cancelScheduledContextUpdate() {
        Future<?> scheduled = myScheduledContextUpdate;
        if (scheduled != null) {
            myScheduledContextUpdate = null;
            scheduled.cancel(false);
        }
    }

    @RequiredUIAccess
    private void scheduleContextUpdate() {
        cancelScheduledContextUpdate();
        myScheduledContextUpdate = UIAccess.current()
            .getScheduler()
            .schedule(this::updateContext, ModalityState.any(), CONTEXT_DELAY, TimeUnit.MILLISECONDS);
    }

    /**
     * The expressions are completed and highlighted as if they were in the class, as soon as it is found.
     */
    @RequiredUIAccess
    private void updateContext() {
        cancelScheduledContextUpdate();

        int request = ++myContextRequest;
        String className = getClassName();
        if (myProject.isDefault() || className.isEmpty()) {
            return;
        }

        DisposableCoroutineScope.launchAsync(
            CurrentUICoroutineContext.of(myProject.coroutineContext()),
            myUIDisposable,
            () -> Coroutine
                .first(ReadLock.<Object, @Nullable PsiElement>apply(
                    ignored -> DumbService.isDumb(myProject) ? null : DebuggerUtilsImpl.getPsiClassAndType(className, myProject).getFirst()
                ))
                .then(UIAction.<@Nullable PsiElement, Object>apply(context -> {
                    if (context != null && request == myContextRequest && context.isValid()) {
                        myLabelEditor.setContext(context);
                        myChildrenEditor.setContext(context);
                        myExpandableEditor.setContext(context);
                        myChildrenTable.setContext(context);
                    }
                    return null;
                }))
        );
    }

    @RequiredUIAccess
    private void updateEnabledState() {
        boolean labelExpression = myLabelKind.getValue() == LabelKind.EXPRESSION;
        myLabelEditor.setEnabled(labelExpression);
        myOnDemandBox.setEnabled(labelExpression);

        boolean childrenExpression = myChildrenKind.getValue() == ChildrenKind.EXPRESSION;
        myChildrenEditor.setEnabled(childrenExpression);
        myExpandableLabel.setEnabled(childrenExpression);
        myExpandableEditor.setEnabled(childrenExpression);

        boolean childrenList = myChildrenKind.getValue() == ChildrenKind.LIST;
        myChildrenTable.setEnabled(childrenList);
        myAppendDefaultChildrenBox.setEnabled(childrenList);
    }

    @RequiredUIAccess
    void setRenderer(@Nullable NodeRenderer renderer) {
        if (renderer instanceof CompoundTypeRenderer compoundRenderer) {
            myRenderer = compoundRenderer;
            myOriginalRenderer = (CompoundTypeRenderer) compoundRenderer.clone();
        }
        else {
            myRenderer = null;
            myOriginalRenderer = null;
        }
        reset();
    }

    boolean isModified() {
        CompoundTypeRenderer renderer = myRenderer;
        CompoundTypeRenderer originalRenderer = myOriginalRenderer;
        if (renderer == null || originalRenderer == null) {
            return false;
        }

        CompoundTypeRenderer cloned = (CompoundTypeRenderer) renderer.clone();
        flushDataTo(cloned);
        // the name and the check box belong to the list
        cloned.setName(originalRenderer.getName());
        cloned.setEnabled(originalRenderer.isEnabled());
        return !DebuggerUtilsEx.externalizableEqual(cloned, originalRenderer);
    }

    @RequiredUIAccess
    void apply() {
        CompoundTypeRenderer renderer = myRenderer;
        if (renderer == null) {
            return;
        }

        myChildrenTable.stopEditing();
        if (isModified()) {
            flushDataTo(renderer);
        }
        myOriginalRenderer = (CompoundTypeRenderer) renderer.clone();
    }

    private void flushDataTo(CompoundTypeRenderer renderer) {
        renderer.setShowType(myShowTypeBox.getValue());

        LabelRenderer labelRenderer = null;
        if (myLabelKind.getValue() == LabelKind.EXPRESSION) {
            labelRenderer = new LabelRenderer();
            labelRenderer.setLabelExpression(TextWithImportsImpl.fromXExpression(myLabelEditor.getExpression()));
            labelRenderer.setOnDemand(myOnDemandBox.getValue());
        }
        renderer.setLabelRenderer(labelRenderer);

        ChildrenRenderer childrenRenderer = null;
        if (myChildrenKind.getValue() == ChildrenKind.EXPRESSION) {
            ExpressionChildrenRenderer expressionRenderer = new ExpressionChildrenRenderer();
            expressionRenderer.setChildrenExpression(TextWithImportsImpl.fromXExpression(myChildrenEditor.getExpression()));
            expressionRenderer.setChildrenExpandable(TextWithImportsImpl.fromXExpression(myExpandableEditor.getExpression()));
            childrenRenderer = expressionRenderer;
        }
        else if (myChildrenKind.getValue() == ChildrenKind.LIST) {
            EnumerationChildrenRenderer enumerationRenderer = new EnumerationChildrenRenderer(myChildrenTable.getChildren());
            enumerationRenderer.setAppendDefaultChildren(myAppendDefaultChildrenBox.getValue());
            childrenRenderer = enumerationRenderer;
        }
        renderer.setChildrenRenderer(childrenRenderer);

        renderer.setClassName(getClassName());
    }

    @RequiredUIAccess
    private void reset() {
        CompoundTypeRenderer renderer = myRenderer;
        myComponent.setVisible(renderer != null);
        if (renderer == null) {
            return;
        }

        myClassNameBox.setValue(renderer.getClassName(), false);

        myShowTypeBox.setValue(renderer.isShowType());

        TextWithImports emptyExpression = new TextWithImportsImpl(CodeFragmentKind.EXPRESSION, "");
        if (renderer.getLabelRenderer() instanceof LabelRenderer labelRenderer) {
            myLabelKind.setValue(LabelKind.EXPRESSION, false);
            setExpression(myLabelEditor, labelRenderer.getLabelExpression());
            myOnDemandBox.setValue(labelRenderer.isOnDemand());
        }
        else {
            myLabelKind.setValue(LabelKind.DEFAULT, false);
            setExpression(myLabelEditor, emptyExpression);
            myOnDemandBox.setValue(false);
        }

        ChildrenKind childrenKind;
        TextWithImports childrenExpression = emptyExpression;
        TextWithImports expandableExpression = emptyExpression;
        List<EnumerationChildrenRenderer.ChildInfo> children = List.of();
        boolean appendDefaultChildren = false;

        ChildrenRenderer childrenRenderer = renderer.getChildrenRenderer();
        if (renderer.isBaseRenderer(childrenRenderer)) {
            childrenKind = ChildrenKind.DEFAULT;
        }
        else if (childrenRenderer instanceof ExpressionChildrenRenderer expressionRenderer) {
            childrenKind = ChildrenKind.EXPRESSION;
            childrenExpression = expressionRenderer.getChildrenExpression();
            expandableExpression = expressionRenderer.getChildrenExpandable();
        }
        else {
            childrenKind = ChildrenKind.LIST;
            if (childrenRenderer instanceof EnumerationChildrenRenderer enumerationRenderer) {
                children = enumerationRenderer.getChildren();
                appendDefaultChildren = enumerationRenderer.isAppendDefaultChildren();
            }
        }

        myChildrenKind.setValue(childrenKind, false);
        setExpression(myChildrenEditor, childrenExpression);
        setExpression(myExpandableEditor, expandableExpression);
        myChildrenTable.setChildren(children);
        myAppendDefaultChildrenBox.setValue(appendDefaultChildren);

        updateEnabledState();
        updateContext();
    }

    @RequiredUIAccess
    private static void setExpression(XDebuggerExpressionEditor editor, TextWithImports expression) {
        editor.setExpression(TextWithImportsImpl.toXExpression(expression));
    }
}
