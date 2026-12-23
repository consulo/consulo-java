/*
 * Copyright 2000-2026 JetBrains s.r.o.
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
package com.intellij.java.impl.refactoring.invertBoolean;

import com.intellij.java.analysis.impl.codeInspection.dataFlow.ContractReturnValue;
import com.intellij.java.analysis.impl.codeInspection.dataFlow.JavaMethodContractUtil;
import com.intellij.java.analysis.impl.codeInspection.dataFlow.StandardMethodContract;
import com.intellij.java.analysis.impl.refactoring.util.LambdaRefactoringUtil;
import com.intellij.java.impl.codeInsight.daemon.impl.RecursiveCallLineMarkerProvider;
import com.intellij.java.impl.ide.util.SuperMethodWarningUtil;
import com.intellij.java.indexing.search.searches.MethodReferencesSearch;
import com.intellij.java.indexing.search.searches.OverridingMethodsSearch;
import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.codeInsight.AnnotationUtil;
import com.intellij.java.language.impl.psi.util.JavaPsiRecordUtil;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiUtil;
import com.siyeh.ig.psiutils.BoolUtils;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.util.query.Query;
import consulo.codeEditor.Editor;
import consulo.java.localize.JavaRefactoringLocalize;
import consulo.language.Language;
import consulo.language.editor.refactoring.invertBoolean.InvertBooleanDelegate;
import consulo.language.editor.refactoring.invertBoolean.InvertBooleanHandler;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.rename.RenameProcessor;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiReference;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.usage.UsageInfo;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.MultiMap;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;

@ExtensionImpl
public final class JavaInvertBooleanDelegate extends InvertBooleanDelegate {
    @Override
    public Language getLanguage() {
        return JavaLanguage.INSTANCE;
    }

    @Override
    public boolean isVisibleOnElement(PsiElement element) {
        return element instanceof PsiVariable || element instanceof PsiMethod;
    }

    @Override
    @RequiredReadAction
    public boolean isAvailableOnElement(PsiElement element) {
        if (element instanceof PsiVariable var) {
            return PsiType.BOOLEAN.equals(var.getType());
        }
        else if (element instanceof PsiMethod method) {
            return PsiType.BOOLEAN.equals(method.getReturnType());
        }
        return false;
    }

    @Override
    @RequiredUIAccess
    public CompletableFuture<@Nullable PsiElement> adjustElementAsync(PsiElement element, Project project, @Nullable Editor editor) {
        if (element instanceof PsiVariable var) {
            if (!PsiType.BOOLEAN.equals(var.getType())) {
                showError(project, editor, RefactoringLocalize.cannotPerformRefactoringWithReason(RefactoringLocalize.invertBooleanWrongType()));
                return CompletableFuture.completedFuture(null);
            }
            if (var instanceof PsiParameter parameter) {
                PsiElement declarationScope = parameter.getDeclarationScope();
                if (declarationScope instanceof PsiMethod method) {
                    int index = method.getParameterList().getParameterIndex(parameter);
                    return SuperMethodWarningUtil.checkSuperMethodAsync(method, RefactoringLocalize.toRefactor())
                        .thenApply(superMethod -> superMethod == null ? null : superMethod.getParameterList().getParameters()[index]);
                }
                else if (declarationScope instanceof PsiForeachStatement) {
                    showError(project, editor, JavaRefactoringLocalize.invertBooleanForeach());
                    return CompletableFuture.completedFuture(null);
                }
            }
            return CompletableFuture.completedFuture(var);
        }
        else if (element instanceof PsiMethod method) {
            if (!PsiType.BOOLEAN.equals(method.getReturnType())) {
                showError(project, editor, RefactoringLocalize.cannotPerformRefactoringWithReason(RefactoringLocalize.invertBooleanWrongType()));
                return CompletableFuture.completedFuture(null);
            }
            return SuperMethodWarningUtil.checkSuperMethodAsync(method, RefactoringLocalize.toRefactor()).thenApply(m -> m);
        }
        return CompletableFuture.completedFuture(null);
    }

    @RequiredUIAccess
    private static void showError(Project project, @Nullable Editor editor, LocalizeValue message) {
        CommonRefactoringUtil.showErrorHint(
            project,
            editor,
            message,
            InvertBooleanHandler.getRefactoringName(),
            InvertBooleanHandler.INVERT_BOOLEAN_HELP_ID
        );
    }

    @RequiredReadAction
    public void collectRefsToInvert(PsiElement namedElement, Collection<? super PsiElement> elementsToInvert) {
        Query<PsiReference> query = namedElement instanceof PsiMethod m
            ? MethodReferencesSearch.search(m)
            : ReferencesSearch.search(namedElement);
        for (PsiReference ref : query.findAll()) {
            PsiElement element = ref.getElement();
            PsiElement parent = PsiUtil.skipParenthesizedExprUp(element.getParent());
            if (parent instanceof PsiReturnStatement) {
                PsiMethod method = PsiTreeUtil.getParentOfType(parent, PsiMethod.class, true, PsiMember.class);
                if (method != null && JavaPsiRecordUtil.getRecordComponentForAccessor(method) != null) {
                    continue; // skip record accessor return statements
                }
            }
            if (!collectElementsToInvert(namedElement, element, elementsToInvert)) {
                collectForeignElementsToInvert(namedElement, element, JavaLanguage.INSTANCE, elementsToInvert);
            }
        }
    }

    @Override
    public boolean collectElementsToInvert(PsiElement namedElement, PsiElement expression, Collection<? super PsiElement> elementsToInvert) {
        boolean toInvert = super.collectElementsToInvert(namedElement, expression, elementsToInvert);
        PsiElement parent = expression.getParent();
        if (parent instanceof PsiAssignmentExpression && !(parent.getParent() instanceof PsiExpressionStatement) || isOperatorAssignment(parent)) {
            elementsToInvert.add(parent);
        }
        return toInvert;
    }

    @Override
    @RequiredReadAction
    public @Nullable PsiElement getElementToInvert(PsiElement namedElement, PsiElement element) {
        if (element instanceof PsiReferenceExpression refExpr) {
            PsiElement parent = refExpr.getParent();
            if (parent instanceof PsiAssignmentExpression assign && refExpr.equals(assign.getLExpression())) {
                return assign.getOperationTokenType() == JavaTokenType.EQ ? assign.getRExpression() : parent;
            }
            else {
                if (namedElement instanceof PsiParameter) { //filter usages in super method calls
                    PsiElement gParent = refExpr.getParent().getParent();
                    if (gParent instanceof PsiMethodCallExpression call && !canInvertReferenceElement(call.getMethodExpression(), true)) {
                        return null;
                    }
                }
                return refExpr;
            }
        }
        return null;
    }

    @RequiredReadAction
    private static boolean canInvertReferenceElement(PsiElement expression, boolean recursive) {
        PsiExpression qualifierExpression = expression instanceof PsiReferenceExpression ref ? ref.getQualifierExpression() : null;
        if (qualifierExpression == null || !"super".equals(qualifierExpression.getText())) {
            PsiElement parent = expression.getParent();
            if (parent instanceof PsiMethodCallExpression call) {
                return !(recursive && RecursiveCallLineMarkerProvider.isRecursiveMethodCall(call));
            }
            else {
                return true;
            }
        }
        return false;
    }

    @Override
    @RequiredWriteAction
    public void replaceWithNegatedExpression(PsiElement expression) {
        if (!(expression instanceof PsiExpression)) {
            return;
        }

        PsiElement target = expression;
        if (target.getParent() instanceof PsiMethodCallExpression) {
            target = target.getParent();
        }
        while (target.getParent() instanceof PsiPrefixExpression prefix && prefix.getOperationTokenType() == JavaTokenType.EXCL) {
            target = target.getParent();
        }

        if (target instanceof PsiMethodReferenceExpression ref) {
            PsiExpression callExpression = LambdaRefactoringUtil.convertToMethodCallInLambdaBody(ref);
            if (callExpression instanceof PsiCallExpression) {
                PsiExpression negatedExpression = JavaPsiFacade.getElementFactory(callExpression.getProject())
                    .createExpressionFromText(BoolUtils.getNegatedExpressionText(callExpression), callExpression);
                callExpression.replace(negatedExpression);
            }
        }
        else if (!(target.getParent() instanceof PsiExpressionStatement) || isOperatorAssignment(target)) {
            PsiExpression negatedExpression = JavaPsiFacade.getElementFactory(target.getProject())
                .createExpressionFromText(BoolUtils.getNegatedExpressionText((PsiExpression) target), target);
            target.replace(negatedExpression);
        }
    }

    private static boolean isOperatorAssignment(PsiElement expression) {
        return expression instanceof PsiAssignmentExpression assignment && assignment.getOperationTokenType() != JavaTokenType.EQ;
    }

    @Override
    @RequiredWriteAction
    public void invertElementInitializer(PsiElement element) {
        if (element instanceof PsiField field && field.getInitializer() == null && !field.hasModifierProperty(PsiModifier.FINAL)) {
            field.setInitializer(JavaPsiFacade.getElementFactory(element.getProject()).createExpressionFromText("true", element));
        }
        else if (element instanceof PsiVariable variable) {
            PsiExpression initializer = variable.getInitializer();
            if (initializer != null) {
                replaceWithNegatedExpression(initializer);
            }
        }
        else if (element instanceof PsiMethod m) {
            updateContract(m);
        }
    }

    @RequiredWriteAction
    private static void updateContract(PsiMethod method) {
        PsiAnnotation annotation = JavaMethodContractUtil.findContractAnnotation(method);
        if (annotation == null || annotation.getOwner() != method.getModifierList()) {
            return;
        }
        String text = AnnotationUtil.getStringAttributeValue(annotation, null);
        if (text == null || text.trim().isEmpty()) {
            return;
        }
        List<StandardMethodContract> contracts;
        try {
            contracts = StandardMethodContract.parseContract(text);
        }
        catch (StandardMethodContract.ParseException ignore) {
            return;
        }
        List<StandardMethodContract> newContracts = ContainerUtil.map(contracts, contract -> {
            ContractReturnValue value = contract.getReturnValue();
            return value instanceof ContractReturnValue.BooleanReturnValue v ? contract.withReturnValue(v.negate()) : contract;
        });
        if (newContracts.equals(contracts)) {
            return;
        }
        PsiAnnotation newAnnotation = JavaMethodContractUtil.updateContract(annotation, newContracts);
        if (newAnnotation != null) {
            annotation.replace(newAnnotation);
        }
    }

    @Override
    @RequiredReadAction
    public void collectRefElements(
        PsiElement element,
        @Nullable RenameProcessor renameProcessor,
        String newName,
        Collection<? super PsiElement> elementsToInvert
    ) {
        collectRefsToInvert(element, elementsToInvert);

        if (element instanceof PsiRecordComponent component) {
            if (renameProcessor != null) {
                PsiMethod accessor = JavaPsiRecordUtil.getAccessorForRecordComponent(component);
                if (accessor != null) {
                    renameProcessor.addElement(accessor, newName);
                }
            }
            if (component.getParent() instanceof PsiRecordHeader header) {
                PsiRecordComponent[] components = header.getRecordComponents();
                int index = -1;
                for (int i = 0; i < components.length; i++) {
                    if (component == components[i]) {
                        index = i;
                        break;
                    }
                }
                if (index < 0) {
                    return;
                }
                PsiClass recordClass = header.getContainingClass();
                if (recordClass == null) {
                    return;
                }
                collectConstructorParameterReferences(JavaPsiRecordUtil.findCanonicalConstructor(recordClass), index, elementsToInvert);
            }
        }

        if (element instanceof PsiMethod method) {
            Collection<PsiMethod> overriders = OverridingMethodsSearch.search(method).findAll();
            if (renameProcessor != null) {
                for (PsiMethod overrider : overriders) {
                    renameProcessor.addElement(overrider, newName);
                }
            }

            Collection<PsiMethod> allMethods = new HashSet<>(overriders);
            allMethods.add(method);

            for (PsiMethod m : allMethods) {
                m.accept(new JavaRecursiveElementWalkingVisitor() {
                    @Override
                    public void visitReturnStatement(PsiReturnStatement statement) {
                        PsiExpression returnValue = statement.getReturnValue();
                        if (returnValue != null && PsiType.BOOLEAN.equals(returnValue.getType())) {
                            elementsToInvert.add(returnValue);
                        }
                    }

                    @Override
                    public void visitClass(PsiClass aClass) {
                    }

                    @Override
                    public void visitLambdaExpression(PsiLambdaExpression expression) {
                    }
                });
            }
        }
        else if (element instanceof PsiParameter param && param.getDeclarationScope() instanceof PsiMethod method) {
            int index = method.getParameterList().getParameterIndex(param);
            assert index >= 0;
            for (PsiReference reference : MethodReferencesSearch.search(method).findAll()) {
                PsiElement parent = reference.getElement().getParent();
                if (parent instanceof PsiAnonymousClass) {
                    parent = parent.getParent();
                }
                if (parent instanceof PsiCall call) {
                    PsiReferenceExpression methodExpression = call instanceof PsiMethodCallExpression m ? m.getMethodExpression() : null;
                    PsiExpressionList argumentList = call.getArgumentList();
                    if (argumentList != null) {
                        PsiExpression[] args = argumentList.getExpressions();
                        if (index < args.length) {
                            if (methodExpression == null
                                || canInvertReferenceElement(
                                methodExpression,
                                args[index] instanceof PsiReferenceExpression ref && ref.resolve() == element
                            )) {
                                elementsToInvert.add(args[index]);
                            }
                        }
                    }
                }
            }
            for (PsiMethod overrider : OverridingMethodsSearch.search(method).findAll()) {
                PsiParameter overriderParameter = overrider.getParameterList().getParameters()[index];
                if (renameProcessor != null) {
                    renameProcessor.addElement(overriderParameter, newName);
                }
                collectRefsToInvert(overriderParameter, elementsToInvert);
            }
        }
    }

    @RequiredReadAction
    private static void collectConstructorParameterReferences(@Nullable PsiMethod constructor, int index, Collection<? super PsiElement> result) {
        if (constructor == null) {
            return;
        }
        for (PsiReference reference : MethodReferencesSearch.search(constructor).findAll()) {
            PsiElement refElement = reference.getElement().getParent();
            if (!(refElement instanceof PsiCall call)) {
                continue;
            }
            PsiExpressionList argumentList = call.getArgumentList();
            if (argumentList == null) {
                continue;
            }
            PsiExpression expression = argumentList.getExpressions()[index];
            if (isThisCall(refElement) && expression instanceof PsiReferenceExpression ref && ref.resolve() instanceof PsiParameter param) {
                if (param.getDeclarationScope() instanceof PsiMethod method) {
                    int newIndex = method.getParameterList().getParameterIndex(param);
                    collectConstructorParameterReferences(method, newIndex, result);
                }
            }
            else {
                result.add(expression);
            }
        }
    }

    private static boolean isThisCall(PsiElement element) {
        return element instanceof PsiMethodCallExpression call
            && call.getMethodExpression().getLastChild() instanceof PsiKeyword keyword
            && PsiUtil.isJavaToken(keyword, JavaTokenType.THIS_KEYWORD);
    }

    @Override
    public void findConflicts(UsageInfo[] usageInfos, MultiMap<PsiElement, LocalizeValue> conflicts) {
        for (UsageInfo info : usageInfos) {
            PsiElement element = info.getElement();
            if (element instanceof PsiMethodReferenceExpression) {
                conflicts.putValue(element, JavaRefactoringLocalize.expandMethodReferenceWarning());
            }
        }
    }
}
