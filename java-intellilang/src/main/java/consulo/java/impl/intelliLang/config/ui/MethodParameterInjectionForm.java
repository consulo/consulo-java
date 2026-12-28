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
package consulo.java.impl.intelliLang.config.ui;

import com.intellij.java.language.impl.ui.JavaClassEditorBox;
import com.intellij.java.language.psi.JavaPsiFacade;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiMethod;
import com.intellij.java.language.psi.PsiModifier;
import com.intellij.java.language.psi.PsiParameter;
import com.intellij.java.language.psi.PsiSubstitutor;
import com.intellij.java.language.psi.PsiType;
import com.intellij.java.language.psi.util.PsiFormatUtil;
import com.intellij.java.language.util.ClassFilter;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.concurrent.coroutine.CurrentUICoroutineContext;
import consulo.application.concurrent.coroutine.DisposableCoroutineScope;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.java.impl.intelliLang.localize.JavaInjectionLocalize;
import consulo.java.impl.intelliLang.config.MethodParameterInjection;
import consulo.language.editor.ui.EditorBox;
import consulo.language.inject.advanced.ui.InjectionAdvancedFields;
import consulo.language.inject.advanced.ui.InjectionForm;
import consulo.language.inject.advanced.ui.InjectionLanguageFields;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.CheckBoxTree;
import consulo.ui.CheckBoxTreePolicy;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.ModalityState;
import consulo.ui.Space;
import consulo.ui.TextAttribute;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.UIAccess;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.image.Image;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.util.FormBuilder;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/**
 * The parameters and the return values of the methods of a class a language is injected into.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
public final class MethodParameterInjectionForm implements InjectionForm<MethodParameterInjection> {
    private static final int LOAD_DELAY = 300;

    /**
     * A method, whose check box stands for its return value, or one of its parameters.
     *
     * @param parameterIndex -1 for the method
     * @param injectable     whether it is a string
     * @param missing        whether the class has no such method any more
     */
    private record Row(
        MethodParameterInjection.MethodInfo info,
        int parameterIndex,
        String text,
        Image icon,
        boolean injectable,
        boolean missing,
        List<Row> parameters
    ) {
        private boolean isEnabled() {
            return parameterIndex < 0 ? info.isReturnFlag() : info.getParamFlags()[parameterIndex];
        }

        private void setEnabled(boolean enabled) {
            if (parameterIndex < 0) {
                info.setReturnFlag(enabled);
            }
            else {
                info.getParamFlags()[parameterIndex] = enabled;
            }
        }

        @Override
        public boolean equals(@Nullable Object o) {
            // the infos of two rows can be equal
            return this == o;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(this);
        }
    }

    private final class Model implements TreeModel<Row> {
        @Override
        public void buildChildren(Function<Row, TreeNode<Row>> nodeFactory, @Nullable Row parent) {
            for (Row row : parent == null ? myRows : parent.parameters()) {
                TreeNode<Row> node = nodeFactory.apply(row);
                node.setLeaf(row.parameters().isEmpty());
                node.setRenderer((value, presentation) -> {
                    presentation.withIcon(value.icon());
                    presentation.append(value.text(), value.missing() ? TextAttribute.ERROR : TextAttribute.REGULAR);
                });
            }
        }
    }

    private final Project myProject;
    private final InjectionLanguageFields myLanguageFields;
    private final EditorBox myClassBox;
    private final CheckBoxTree<Row> myTree;
    private final InjectionAdvancedFields myAdvancedFields;

    private final String myOriginalClassName;
    private final Collection<MethodParameterInjection.MethodInfo> myOriginalInfos;

    private List<Row> myRows = List.of();
    private String myShownClassName = "";
    private @Nullable Disposable myUIDisposable;
    private @Nullable Future<?> myScheduled;
    private @Nullable Disposable myLoading;

    @RequiredUIAccess
    public MethodParameterInjectionForm(Project project, MethodParameterInjection injection) {
        myProject = project;
        myOriginalClassName = injection.getClassName();
        myOriginalInfos = List.copyOf(injection.getMethodInfos());

        myLanguageFields = new InjectionLanguageFields(project, injection);
        myClassBox = JavaClassEditorBox.create(
            project,
            myOriginalClassName,
            JavaInjectionLocalize.dialogTitleChooseClass(),
            ClassFilter.ALL
        );
        myClassBox.addValueListener(event -> scheduleLoad());

        myTree = CheckBoxTree.create(new Model());
        myTree.setCheckPolicy(CheckBoxTreePolicy.INDEPENDENT);
        myTree.setCheckableFilter(Row::injectable);
        myTree.setSpeedSearchConverter(node -> node.getValue() instanceof Row row ? row.text() : "");
        myTree.addCheckListener(event -> event.getValue().setEnabled(event.isChecked()));

        myAdvancedFields = new InjectionAdvancedFields(project, injection);
    }

    @RequiredUIAccess
    @Override
    public Component createComponent(Disposable uiDisposable) {
        myUIDisposable = uiDisposable;
        Disposer.register(uiDisposable, myTree.destroyHook());
        Disposer.register(uiDisposable, this::cancel);

        FormBuilder topBuilder = FormBuilder.create();
        myLanguageFields.addTo(topBuilder);
        topBuilder.addLabeled(JavaInjectionLocalize.injectionFormClass(), myClassBox);

        FormBuilder bottomBuilder = FormBuilder.create();
        myAdvancedFields.addTo(bottomBuilder);

        DockLayout layout = DockLayout.create(Space.MEDIUM);
        layout.top(topBuilder.build());
        layout.center(
            DockLayout.create(Space.SMALL)
                .top(Label.create(JavaInjectionLocalize.injectionFormMethods()))
                .center(ScrollableLayout.create(myTree))
        );
        layout.bottom(bottomBuilder.build());

        load();
        return layout;
    }

    private String getClassName() {
        return StringUtil.notNullize(myClassBox.getValue()).trim();
    }

    private void cancel() {
        Future<?> scheduled = myScheduled;
        if (scheduled != null) {
            myScheduled = null;
            scheduled.cancel(false);
        }
        Disposable loading = myLoading;
        if (loading != null) {
            myLoading = null;
            Disposer.dispose(loading);
        }
    }

    @RequiredUIAccess
    private void scheduleLoad() {
        if (myUIDisposable == null) {
            return;
        }
        cancel();
        myScheduled = UIAccess.current().getScheduler().schedule(this::load, ModalityState.any(), LOAD_DELAY, TimeUnit.MILLISECONDS);
    }

    @RequiredUIAccess
    private void load() {
        cancel();

        String className = getClassName();
        Disposable loading = Disposable.newDisposable("MethodParameterInjectionForm");
        Disposer.register(myUIDisposable, loading);
        myLoading = loading;

        DisposableCoroutineScope.launchAsync(
            CurrentUICoroutineContext.of(myProject.coroutineContext()),
            loading,
            () -> Coroutine
                .first(ReadLock.<Object, List<Row>>apply(ignored -> createRows(className)))
                .then(UIAction.<List<Row>, Object>apply(rows -> {
                    if (myLoading == loading) {
                        myLoading = null;
                        showRows(className, rows);
                        Disposer.dispose(loading);
                    }
                    return null;
                }))
        );
    }

    @RequiredUIAccess
    private void showRows(String className, List<Row> rows) {
        myRows = rows;
        myShownClassName = className;
        for (Row method : rows) {
            myTree.setChecked(method, method.isEnabled());
            for (Row parameter : method.parameters()) {
                myTree.setChecked(parameter, parameter.isEnabled());
            }
        }
        myTree.refreshAll().whenCompleteAsync((ignored, error) -> myTree.expandAll(), UIAccess.current());
    }

    /**
     * The methods of the class, with the flags of the injection when it is still the class of it.
     */
    @RequiredReadAction
    private List<Row> createRows(String className) {
        Map<String, Row> rows = new LinkedHashMap<>();
        Map<String, MethodParameterInjection.MethodInfo> originalInfos = new LinkedHashMap<>();
        if (className.equals(myOriginalClassName)) {
            for (MethodParameterInjection.MethodInfo info : myOriginalInfos) {
                originalInfos.put(info.getMethodSignature(), info);
            }
        }

        if (!className.isEmpty() && !myProject.isDefault()) {
            PsiClass[] classes = JavaPsiFacade.getInstance(myProject).findClasses(className, GlobalSearchScope.allScope(myProject));
            for (PsiClass psiClass : classes) {
                List<PsiMethod> methods = new ArrayList<>(List.of(psiClass.getMethods()));
                methods.sort(Comparator.comparing(PsiMethod::getName).thenComparing(method -> method.getParameterList().getParametersCount()));
                for (PsiMethod method : methods) {
                    if (method.hasModifierProperty(PsiModifier.PRIVATE)
                        || method.hasModifierProperty(PsiModifier.PACKAGE_LOCAL)
                        || !hasInjectable(method)) {
                        continue;
                    }

                    MethodParameterInjection.MethodInfo info = MethodParameterInjection.createMethodInfo(method);
                    if (rows.containsKey(info.getMethodSignature())) {
                        continue;
                    }
                    MethodParameterInjection.MethodInfo originalInfo = originalInfos.remove(info.getMethodSignature());
                    if (originalInfo != null) {
                        boolean[] flags = originalInfo.getParamFlags();
                        System.arraycopy(flags, 0, info.getParamFlags(), 0, Math.min(flags.length, info.getParamFlags().length));
                        info.setReturnFlag(originalInfo.isReturnFlag());
                    }
                    rows.put(info.getMethodSignature(), createRow(method, info, false));
                }
            }
        }

        // the class was changed, or its library is not there
        originalInfos.forEach((signature, info) -> {
            PsiMethod method = MethodParameterInjection.makeMethod(myProject, signature);
            if (method != null) {
                rows.put(signature, createRow(method, info.copy(), true));
            }
        });
        return List.copyOf(rows.values());
    }

    private boolean isInjectable(@Nullable PsiType type) {
        return MethodParameterInjection.isInjectable(type, myProject);
    }

    @RequiredReadAction
    private boolean hasInjectable(PsiMethod method) {
        if (isInjectable(method.getReturnType())) {
            return true;
        }
        for (PsiParameter parameter : method.getParameterList().getParameters()) {
            if (isInjectable(parameter.getType())) {
                return true;
            }
        }
        return false;
    }

    @RequiredReadAction
    private Row createRow(PsiMethod method, MethodParameterInjection.MethodInfo info, boolean missing) {
        List<Row> parameters = new ArrayList<>();
        PsiParameter[] psiParameters = method.getParameterList().getParameters();
        for (int i = 0; i < Math.min(psiParameters.length, info.getParamFlags().length); i++) {
            parameters.add(new Row(
                info,
                i,
                PsiFormatUtil.formatVariable(psiParameters[i], PsiFormatUtil.SHOW_NAME | PsiFormatUtil.SHOW_TYPE, PsiSubstitutor.EMPTY),
                PlatformIconGroup.nodesParameter(),
                isInjectable(psiParameters[i].getType()) || info.getParamFlags()[i],
                missing,
                List.of()
            ));
        }
        String text = PsiFormatUtil.formatMethod(
            method,
            PsiSubstitutor.EMPTY,
            PsiFormatUtil.SHOW_NAME | PsiFormatUtil.SHOW_PARAMETERS,
            PsiFormatUtil.SHOW_NAME | PsiFormatUtil.SHOW_TYPE
        );
        return new Row(
            info,
            -1,
            text,
            PlatformIconGroup.nodesMethod(),
            isInjectable(method.getReturnType()) || info.isReturnFlag(),
            missing,
            parameters
        );
    }

    @RequiredUIAccess
    @Override
    public void apply(MethodParameterInjection injection) throws ConfigurationException {
        String className = getClassName();
        if (className.isEmpty()) {
            throw new ConfigurationException(JavaInjectionLocalize.injectionFormErrorClass());
        }
        if (!className.equals(myShownClassName)) {
            throw new ConfigurationException(JavaInjectionLocalize.injectionFormErrorLoading());
        }

        List<MethodParameterInjection.MethodInfo> infos = new ArrayList<>();
        for (Row method : myRows) {
            if (method.info().isEnabled()) {
                infos.add(method.info());
            }
        }

        myAdvancedFields.apply(injection);
        myLanguageFields.apply(injection);
        injection.setClassName(className);
        injection.setMethodInfos(infos);
    }
}
