/*
 * Copyright 2000-2009 JetBrains s.r.o.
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

/**
 * created at Sep 17, 2001
 *
 * @author Jeka
 */
package com.intellij.java.impl.refactoring.changeSignature;

import com.intellij.java.impl.refactoring.util.CanonicalTypes;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.*;
import com.intellij.java.language.util.VisibilityUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.java.impl.refactoring.changeSignature.ChangeSignatureUsageProcessorEx;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.editor.refactoring.changeSignature.ChangeSignatureProcessorBase;
import consulo.language.editor.refactoring.changeSignature.ChangeSignatureUsageProcessor;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.rename.RenameUtil;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.MessageBoxes;
import consulo.usage.UsageInfo;
import consulo.usage.UsageViewDescriptor;
import consulo.util.collection.MultiMap;
import consulo.util.lang.ref.SimpleReference;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;

public class ChangeSignatureProcessor extends ChangeSignatureProcessorBase {
    private static final Logger LOG = Logger.getInstance(ChangeSignatureProcessor.class);

    private List<UsageInfo> myCovariantOverriderInfos = List.of();

    @RequiredReadAction
    public ChangeSignatureProcessor(
        Project project,
        PsiMethod method,
        boolean generateDelegate,
        @PsiModifier.ModifierConstant String newVisibility,
        String newName,
        PsiType newType,
        ParameterInfoImpl[] parameterInfo
    ) {
        this(
            project,
            method,
            generateDelegate,
            newVisibility,
            newName,
            newType != null ? CanonicalTypes.createTypeWrapper(newType) : null,
            parameterInfo,
            null,
            null,
            null
        );
    }

    @RequiredReadAction
    public ChangeSignatureProcessor(
        Project project,
        PsiMethod method,
        boolean generateDelegate,
        @PsiModifier.ModifierConstant String newVisibility,
        String newName,
        PsiType newType,
        ParameterInfoImpl[] parameterInfo,
        ThrownExceptionInfo[] exceptionInfos
    ) {
        this(
            project,
            method,
            generateDelegate,
            newVisibility,
            newName,
            newType != null ? CanonicalTypes.createTypeWrapper(newType) : null,
            parameterInfo,
            exceptionInfos,
            null,
            null
        );
    }

    @RequiredReadAction
    public ChangeSignatureProcessor(
        Project project,
        PsiMethod method,
        boolean generateDelegate,
        @PsiModifier.ModifierConstant String newVisibility,
        String newName,
        CanonicalTypes.Type newType,
        ParameterInfoImpl[] parameterInfo,
        ThrownExceptionInfo[] thrownExceptions,
        Set<PsiMethod> propagateParametersMethods,
        Set<PsiMethod> propagateExceptionsMethods
    ) {
        this(
            project,
            generateChangeInfo(
                method,
                generateDelegate,
                newVisibility,
                newName,
                newType,
                parameterInfo,
                thrownExceptions,
                propagateParametersMethods,
                propagateExceptionsMethods
            )
        );
    }

    @RequiredReadAction
    public ChangeSignatureProcessor(Project project, JavaChangeInfo changeInfo) {
        super(project, changeInfo);
        LOG.assertTrue(myChangeInfo.getMethod().isValid());
    }

    @RequiredReadAction
    private static JavaChangeInfo generateChangeInfo(
        PsiMethod method,
        boolean generateDelegate,
        @PsiModifier.ModifierConstant String newVisibility,
        String newName,
        CanonicalTypes.Type newType,
        ParameterInfoImpl[] parameterInfo,
        ThrownExceptionInfo[] thrownExceptions,
        Set<PsiMethod> propagateParametersMethods,
        Set<PsiMethod> propagateExceptionsMethods
    ) {
        Set<PsiMethod> myPropagateParametersMethods = propagateParametersMethods != null ? propagateParametersMethods : new HashSet<>();
        Set<PsiMethod> myPropagateExceptionsMethods = propagateExceptionsMethods != null ? propagateExceptionsMethods : new HashSet<>();

        LOG.assertTrue(method.isValid());
        if (newVisibility == null) {
            newVisibility = VisibilityUtil.getVisibilityModifier(method.getModifierList());
        }

        return new JavaChangeInfoImpl(
            newVisibility,
            method,
            newName,
            newType,
            parameterInfo,
            thrownExceptions,
            generateDelegate,
            myPropagateParametersMethods,
            myPropagateExceptionsMethods
        );
    }

    @Override
    protected UsageViewDescriptor createUsageViewDescriptor(UsageInfo[] usages) {
        return new ChangeSignatureViewDescriptor(getChangeInfo().getMethod());
    }

    @Override
    public JavaChangeInfoImpl getChangeInfo() {
        return (JavaChangeInfoImpl) super.getChangeInfo();
    }

    @Override
    protected void refreshElements(PsiElement[] elements) {
        boolean condition = elements.length == 1 && elements[0] instanceof PsiMethod;
        LOG.assertTrue(condition);
        getChangeInfo().updateMethod((PsiMethod) elements[0]);
    }

    /**
     * The extensions' conflicts, the conflicting usages taken out of the usages, and the overriders whose return type stays
     * covariant, which the user is asked about after the conflicts.
     */
    @Override
    @RequiredReadAction
    protected void collectConflicts(SimpleReference<UsageInfo[]> refUsages, MultiMap<PsiElement, LocalizeValue> conflicts) {
        myCovariantOverriderInfos = List.of();
        super.collectConflicts(refUsages, conflicts);

        UsageInfo[] usagesIn = refUsages.get();
        RenameUtil.addConflictDescriptions(usagesIn, conflicts);
        Set<UsageInfo> usagesSet = new LinkedHashSet<>(Arrays.asList(usagesIn));
        RenameUtil.removeConflictUsages(usagesSet);
        refUsages.set(usagesSet.toArray(new UsageInfo[usagesSet.size()]));

        if (myChangeInfo.isReturnTypeChanged()) {
            myCovariantOverriderInfos = findCovariantOverriders(usagesSet);
        }
    }

    @Override
    @RequiredUIAccess
    protected CompletableFuture<Boolean> preprocessUsagesAsync(
        SimpleReference<UsageInfo[]> refUsages,
        MultiMap<PsiElement, LocalizeValue> conflicts
    ) {
        List<ChangeSignatureUsageProcessorEx> processors = new ArrayList<>();
        myProject.getApplication().getExtensionPoint(ChangeSignatureUsageProcessor.class).forEach(processor -> {
            if (processor instanceof ChangeSignatureUsageProcessorEx processorEx) {
                processors.add(processorEx);
            }
        });

        return continueOnUI(
            setupDefaultValues(processors.iterator(), refUsages),
            cancelled -> {
                if (cancelled) {
                    return CompletableFuture.completedFuture(Boolean.FALSE);
                }
                return continueOnUI(
                    askAboutConflictsAsync(conflicts, refUsages.get()),
                    proceed -> {
                        if (!proceed) {
                            return CompletableFuture.completedFuture(Boolean.FALSE);
                        }
                        return askToRemoveCovariantOverriders(refUsages).thenApply(ignored -> {
                            prepareSuccessful();
                            return Boolean.TRUE;
                        });
                    }
                );
            }
        );
    }

    /**
     * @return whether the user cancelled the refactoring
     */
    @RequiredUIAccess
    private CompletableFuture<Boolean> setupDefaultValues(
        Iterator<ChangeSignatureUsageProcessorEx> processors,
        SimpleReference<UsageInfo[]> refUsages
    ) {
        if (!processors.hasNext()) {
            return CompletableFuture.completedFuture(Boolean.FALSE);
        }
        return processors.next()
            .setupDefaultValuesAsync(myChangeInfo, refUsages, myProject)
            .thenCompose(cancelled -> cancelled ? CompletableFuture.completedFuture(Boolean.TRUE) : setupDefaultValues(processors, refUsages));
    }

    @RequiredReadAction
    private List<UsageInfo> findCovariantOverriders(Set<UsageInfo> usages) {
        if (!PsiUtil.isLanguageLevel5OrHigher(myChangeInfo.getMethod())) {
            return List.of();
        }
        List<UsageInfo> covariantOverriderInfos = new ArrayList<>();
        for (UsageInfo usageInfo : usages) {
            if (usageInfo instanceof OverriderUsageInfo info) {
                PsiMethod overrider = info.getElement();
                PsiMethod baseMethod = info.getBaseMethod();
                PsiSubstitutor substitutor = calculateSubstitutor(overrider, baseMethod);
                PsiType type;
                try {
                    type = substitutor.substitute(getChangeInfo().newReturnType.getType(myChangeInfo.getMethod(), myManager));
                }
                catch (IncorrectOperationException e) {
                    LOG.error(e);
                    return List.of();
                }
                PsiType overriderType = overrider.getReturnType();
                if (overriderType != null && type.isAssignableFrom(overriderType)) {
                    covariantOverriderInfos.add(usageInfo);
                }
            }
        }

        // to be able to do filtering
        preprocessCovariantOverriders(covariantOverriderInfos);
        return covariantOverriderInfos;
    }

    @RequiredUIAccess
    private CompletableFuture<?> askToRemoveCovariantOverriders(SimpleReference<UsageInfo[]> refUsages) {
        List<UsageInfo> covariantOverriderInfos = myCovariantOverriderInfos;
        if (covariantOverriderInfos.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        CompletableFuture<Boolean> process = myProject.getApplication().isUnitTestMode()
            ? CompletableFuture.completedFuture(Boolean.FALSE)
            : isProcessCovariantOverridersAsync();
        return process.thenApply(processOverriders -> {
            if (!processOverriders) {
                Set<UsageInfo> usages = new LinkedHashSet<>(Arrays.asList(refUsages.get()));
                covariantOverriderInfos.forEach(usages::remove);
                refUsages.set(usages.toArray(new UsageInfo[usages.size()]));
            }
            return null;
        });
    }

    /**
     * Called in the background read action which collects the conflicts.
     */
    @RequiredReadAction
    protected void preprocessCovariantOverriders(List<UsageInfo> covariantOverriderInfos) {
    }

    @RequiredUIAccess
    protected CompletableFuture<Boolean> isProcessCovariantOverridersAsync() {
        return MessageBoxes.yesNo()
            .asQuestion()
            .title(JavaChangeSignatureHandler.REFACTORING_NAME)
            .text(RefactoringLocalize.doYouWantToProcessOverridingMethodsWithCovariantReturnType())
            .showAsync(myProject)
            .thenApply(Boolean.TRUE::equals);
    }

    @RequiredWriteAction
    public static void makeEmptyBody(PsiElementFactory factory, PsiMethod delegate) throws IncorrectOperationException {
        PsiCodeBlock body = delegate.getBody();
        if (body != null) {
            body.replace(factory.createCodeBlock());
        }
        else {
            delegate.add(factory.createCodeBlock());
        }
        PsiUtil.setModifierProperty(delegate, PsiModifier.ABSTRACT, false);
    }

    @Nullable
    public static PsiCallExpression addDelegatingCallTemplate(PsiMethod delegate, String newName) throws IncorrectOperationException {
        Project project = delegate.getProject();
        PsiElementFactory factory = JavaPsiFacade.getInstance(project).getElementFactory();
        PsiCodeBlock body = delegate.getBody();
        assert body != null;
        PsiCallExpression callExpression;
        if (delegate.isConstructor()) {
            PsiElement callStatement = factory.createStatementFromText("this();", null);
            callStatement = CodeStyleManager.getInstance(project).reformat(callStatement);
            callStatement = body.add(callStatement);
            callExpression = (PsiCallExpression) ((PsiExpressionStatement) callStatement).getExpression();
        }
        else if (PsiType.VOID.equals(delegate.getReturnType())) {
            PsiElement callStatement = factory.createStatementFromText(newName + "();", null);
            callStatement = CodeStyleManager.getInstance(project).reformat(callStatement);
            callStatement = body.add(callStatement);
            callExpression = (PsiCallExpression) ((PsiExpressionStatement) callStatement).getExpression();
        }
        else {
            PsiElement callStatement = factory.createStatementFromText("return " + newName + "();", null);
            callStatement = CodeStyleManager.getInstance(project).reformat(callStatement);
            callStatement = body.add(callStatement);
            callExpression = (PsiCallExpression) ((PsiReturnStatement) callStatement).getReturnValue();
        }
        return callExpression;
    }

    public static PsiSubstitutor calculateSubstitutor(PsiMethod derivedMethod, PsiMethod baseMethod) {
        PsiSubstitutor substitutor;
        if (derivedMethod.getManager().areElementsEquivalent(derivedMethod, baseMethod)) {
            substitutor = PsiSubstitutor.EMPTY;
        }
        else {
            PsiClass baseClass = baseMethod.getContainingClass();
            PsiClass derivedClass = derivedMethod.getContainingClass();
            if (baseClass != null && derivedClass != null && InheritanceUtil.isInheritorOrSelf(derivedClass, baseClass, true)) {
                PsiSubstitutor superClassSubstitutor =
                    TypeConversionUtil.getSuperClassSubstitutor(baseClass, derivedClass, PsiSubstitutor.EMPTY);
                MethodSignature superMethodSignature = baseMethod.getSignature(superClassSubstitutor);
                MethodSignature methodSignature = derivedMethod.getSignature(PsiSubstitutor.EMPTY);
                PsiSubstitutor superMethodSubstitutor =
                    MethodSignatureUtil.getSuperMethodSignatureSubstitutor(methodSignature, superMethodSignature);
                substitutor = superMethodSubstitutor != null ? superMethodSubstitutor : superClassSubstitutor;
            }
            else {
                substitutor = PsiSubstitutor.EMPTY;
            }
        }
        return substitutor;
    }
}
