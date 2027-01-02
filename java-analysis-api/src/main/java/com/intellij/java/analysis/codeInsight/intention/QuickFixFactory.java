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
package com.intellij.java.analysis.codeInsight.intention;

import com.intellij.java.language.LanguageLevel;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PropertyMemberType;
import consulo.annotation.DeprecationInfo;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.application.Application;
import consulo.language.ast.IElementType;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.LocalQuickFixOnPsiElement;
import consulo.language.editor.intention.QuickFixActionRegistrar;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiNamedElement;
import consulo.language.psi.PsiReference;
import consulo.localize.LocalizeValue;
import consulo.module.Module;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * @author cdr
 */
@ServiceAPI(ComponentScope.APPLICATION)
public abstract class QuickFixFactory {
    public interface ModifierFixBuilder {
        default ModifierFixBuilder add(@PsiModifier.ModifierConstant String modifier) {
            return toggle(modifier, true);
        }

        default ModifierFixBuilder remove(@PsiModifier.ModifierConstant String modifier) {
            return toggle(modifier, false);
        }

        ModifierFixBuilder toggle(@PsiModifier.ModifierConstant String modifier, boolean shouldHave);

        ModifierFixBuilder showContainingClass();

        @RequiredReadAction
        public abstract LocalQuickFix create();
    }

    public static QuickFixFactory getInstance() {
        return Application.get().getInstance(QuickFixFactory.class);
    }

    public abstract ModifierFixBuilder createModifierFixBuilder(PsiModifierList modifierList);

    public abstract ModifierFixBuilder createModifierFixBuilder(PsiModifierListOwner owner);

    public abstract LocalQuickFix createMethodReturnFix(
        PsiMethod method,
        PsiType toReturn,
        boolean fixWholeHierarchy
    );

    public abstract LocalQuickFix createAddMethodFix(PsiMethod method, PsiClass toClass);

    public abstract LocalQuickFix createAddMethodFix(
        String methodText,
        PsiClass toClass,
        String... exceptions
    );

    /**
     * @param psiElement psiClass or enum constant without class initializer
     */
    public abstract LocalQuickFix createImplementMethodsFix(PsiElement psiElement);

    public abstract LocalQuickFix createAssignmentToComparisonFix(PsiAssignmentExpression expr);

    public abstract LocalQuickFix createImplementMethodsFix(PsiClass psiElement);

    public abstract LocalQuickFixOnPsiElement createMethodThrowsFix(
        PsiMethod method,
        PsiClassType exceptionClass,
        boolean shouldThrow,
        boolean showContainingClass
    );

    public abstract LocalQuickFix createAddDefaultConstructorFix(PsiClass aClass);

    @Nullable
    public abstract LocalQuickFix createAddConstructorFix(
        PsiClass aClass,
        @PsiModifier.ModifierConstant String modifier
    );

    public abstract LocalQuickFix createMethodParameterTypeFix(
        PsiMethod method,
        int index,
        PsiType newType,
        boolean fixWholeHierarchy
    );

    public abstract LocalQuickFix createMakeClassInterfaceFix(PsiClass aClass);

    public abstract LocalQuickFix createMakeClassInterfaceFix(
        PsiClass aClass,
        boolean makeInterface
    );

    public abstract LocalQuickFix createExtendsListFix(
        PsiClass aClass,
        PsiClassType typeToExtendFrom,
        boolean toAdd
    );

    public abstract LocalQuickFix createRemoveUnusedParameterFix(PsiParameter parameter);

    public abstract LocalQuickFix createRemoveUnusedVariableFix(PsiVariable variable);

    @Nullable
    public abstract LocalQuickFix createCreateClassOrPackageFix(
        PsiElement context,
        String qualifiedName,
        boolean createClass,
        String superClass
    );

    @Nullable
    public abstract LocalQuickFix createCreateClassOrInterfaceFix(
        PsiElement context,
        String qualifiedName,
        boolean createClass,
        String superClass
    );

    public abstract LocalQuickFix createCreateFieldOrPropertyFix(
        PsiClass aClass,
        String name,
        PsiType type,
        PropertyMemberType targetMember,
        PsiAnnotation... annotations
    );

    public abstract LocalQuickFix createSetupJDKFix();

    public abstract LocalQuickFix createAddExceptionToCatchFix();

    public abstract LocalQuickFix createAddExceptionToThrowsFix(PsiElement element);

    public abstract LocalQuickFix createAddExceptionFromFieldInitializerToConstructorThrowsFix(PsiElement element);

    public abstract LocalQuickFix createSurroundWithTryCatchFix(PsiElement element);

    public abstract LocalQuickFix createGeneralizeCatchFix(PsiElement element, PsiClassType type);

    public abstract LocalQuickFix createChangeToAppendFix(
        IElementType sign,
        PsiType type,
        PsiAssignmentExpression assignment
    );

    public abstract LocalQuickFix createAddTypeCastFix(PsiType type, PsiExpression expression);

    public abstract LocalQuickFix createWrapExpressionFix(PsiType type, PsiExpression expression);

    public abstract LocalQuickFix createReuseVariableDeclarationFix(PsiLocalVariable variable);

    public abstract LocalQuickFix createConvertToStringLiteralAction();

    public abstract LocalQuickFix createDeleteCatchFix(PsiParameter parameter);

    public abstract LocalQuickFix createDeleteMultiCatchFix(PsiTypeElement element);

    public abstract LocalQuickFix createConvertSwitchToIfIntention(PsiSwitchStatement statement);

    public abstract LocalQuickFix createNegationBroadScopeFix(PsiPrefixExpression expr);

    public abstract LocalQuickFix createCreateFieldFromUsageFix(PsiReferenceExpression place);

    public abstract LocalQuickFix createReplaceWithListAccessFix(PsiArrayAccessExpression expression);

    public abstract LocalQuickFix createAddNewArrayExpressionFix(PsiArrayInitializerExpression expression);

    public abstract LocalQuickFix createMoveCatchUpFix(PsiCatchSection section, PsiCatchSection section1);

    public abstract LocalQuickFix createRenameWrongRefFix(PsiReferenceExpression ref);

    public abstract LocalQuickFix createRemoveQualifierFix(
        PsiExpression qualifier,
        PsiReferenceExpression expression,
        PsiClass resolved
    );

    public abstract LocalQuickFix createRemoveParameterListFix(PsiMethod parent);

    public abstract LocalQuickFix createShowModulePropertiesFix(PsiElement element);

    public abstract LocalQuickFix createShowModulePropertiesFix(Module module);

    public abstract LocalQuickFix createIncreaseLanguageLevelFix(LanguageLevel level);

    public abstract LocalQuickFix createChangeParameterClassFix(PsiClass aClass, PsiClassType type);

    public abstract LocalQuickFix createReplaceInaccessibleFieldWithGetterSetterFix(
        PsiElement element,
        PsiMethod getter,
        boolean isSetter
    );

    public abstract LocalQuickFix createSurroundWithArrayFix(@Nullable PsiCall methodCall, @Nullable PsiExpression expression);

    public abstract LocalQuickFix createImplementAbstractClassMethodsFix(PsiElement elementToHighlight);

    public abstract LocalQuickFix createMoveClassToSeparateFileFix(PsiClass aClass);

    public abstract LocalQuickFix createRenameFileFix(String newName);

    public abstract LocalQuickFix createRenameElementFix(PsiNamedElement element);

    public abstract LocalQuickFix createRenameElementFix(
        PsiNamedElement element,
        String newName
    );

    public abstract LocalQuickFix createChangeExtendsToImplementsFix(PsiClass aClass, PsiClassType classToExtendFrom);

    public abstract LocalQuickFix createCreateConstructorMatchingSuperFix(PsiClass aClass);

    public abstract LocalQuickFix createRemoveNewQualifierFix(PsiNewExpression expression, @Nullable PsiClass aClass);

    public abstract LocalQuickFix createSuperMethodReturnFix(PsiMethod superMethod, PsiType superMethodType);

    public abstract LocalQuickFix createInsertNewFix(PsiMethodCallExpression call, PsiClass aClass);

    public abstract LocalQuickFix createAddMethodBodyFix(PsiMethod method);

    public abstract LocalQuickFix createDeleteMethodBodyFix(PsiMethod method);

    public abstract LocalQuickFix createInsertSuperFix(PsiMethod constructor);

    public abstract LocalQuickFix createInsertThisFix(PsiMethod constructor);

    public abstract LocalQuickFix createChangeMethodSignatureFromUsageFix(
        PsiMethod targetMethod,
        PsiExpression[] expressions,
        PsiSubstitutor substitutor,
        PsiElement context,
        boolean changeAllUsages,
        int minUsagesNumberToShowDialog
    );

    public abstract LocalQuickFix createChangeMethodSignatureFromUsageReverseOrderFix(
        PsiMethod targetMethod,
        PsiExpression[] expressions,
        PsiSubstitutor substitutor,
        PsiElement context,
        boolean changeAllUsages,
        int minUsagesNumberToShowDialog
    );

    public abstract LocalQuickFix createCreateMethodFromUsageFix(PsiMethodCallExpression call);

    public abstract LocalQuickFix createCreateMethodFromUsageFix(PsiMethodReferenceExpression methodReferenceExpression);

    public abstract LocalQuickFix createCreateAbstractMethodFromUsageFix(PsiMethodCallExpression call);

    public abstract LocalQuickFix createCreatePropertyFromUsageFix(PsiMethodCallExpression call);

    public abstract LocalQuickFix createCreateConstructorFromSuperFix(PsiMethodCallExpression call);

    public abstract LocalQuickFix createCreateConstructorFromThisFix(PsiMethodCallExpression call);

    public abstract LocalQuickFix createCreateGetterSetterPropertyFromUsageFix(PsiMethodCallExpression call);

    public abstract LocalQuickFix createStaticImportMethodFix(PsiMethodCallExpression call);

    public abstract LocalQuickFix createReplaceAddAllArrayToCollectionFix(PsiMethodCallExpression call);

    public abstract LocalQuickFix createCreateConstructorFromCallFix(PsiConstructorCall call);

    public abstract List<LocalQuickFix> getVariableTypeFromCallFixes(
        PsiMethodCallExpression call,
        PsiExpressionList list
    );

    public abstract LocalQuickFix createAddReturnFix(PsiMethod method);

    public abstract LocalQuickFix createAddVariableInitializerFix(PsiVariable variable);

    public abstract LocalQuickFix createDeferFinalAssignmentFix(
        PsiVariable variable,
        PsiReferenceExpression expression
    );

    public abstract LocalQuickFix createVariableAccessFromInnerClassFix(PsiVariable variable, PsiElement scope);

    public abstract LocalQuickFix createCreateConstructorParameterFromFieldFix(PsiField field);

    public abstract LocalQuickFix createInitializeFinalFieldInConstructorFix(PsiField field);

    public abstract LocalQuickFix createRemoveTypeArgumentsFix(PsiElement variable);

    public abstract LocalQuickFix createChangeClassSignatureFromUsageFix(
        PsiClass owner,
        PsiReferenceParameterList parameterList
    );

    public abstract LocalQuickFix createReplacePrimitiveWithBoxedTypeAction(
        PsiTypeElement element,
        String typeName,
        String boxedTypeName
    );

    public abstract LocalQuickFix createMakeVarargParameterLastFix(PsiParameter parameter);

    public abstract LocalQuickFix createMoveBoundClassToFrontFix(PsiClass aClass, PsiClassType type);

    public abstract void registerPullAsAbstractUpFixes(PsiMethod method, QuickFixActionRegistrar registrar);

    public abstract LocalQuickFix createCreateAnnotationMethodFromUsageFix(PsiNameValuePair pair);

    public abstract LocalQuickFix createOptimizeImportsFix(boolean onTheFly);

    public abstract void registerFixesForUnusedParameter(PsiParameter parameter, Object highlightInfo);

    public abstract LocalQuickFix createAddToDependencyInjectionAnnotationsFix(
        Project project,
        String qualifiedName,
        String element
    );

    public abstract LocalQuickFix createAddToImplicitlyWrittenFieldsFix(Project project, String qualifiedName);

    public abstract LocalQuickFix createCreateGetterOrSetterFix(boolean createGetter, boolean createSetter, PsiField field);

    public abstract LocalQuickFix createRenameToIgnoredFix(PsiNamedElement namedElement);

    public abstract LocalQuickFix createEnableOptimizeImportsOnTheFlyFix();

    public abstract LocalQuickFix createDeleteFix(PsiElement element);

    public abstract LocalQuickFix createDeleteFix(PsiElement element, LocalizeValue text);

    public abstract LocalQuickFix createDeleteSideEffectAwareFix(PsiExpressionStatement statement);

    public abstract LocalQuickFix createSafeDeleteFix(PsiElement element);

    @Nullable
    public abstract List<LocalQuickFix> registerOrderEntryFixes(PsiReference reference);

    public abstract LocalQuickFix createAddMissingRequiredAnnotationParametersFix(
        PsiAnnotation annotation,
        PsiMethod[] annotationMethods,
        Collection<String> missedElements
    );

    public abstract LocalQuickFix createSurroundWithQuotesAnnotationParameterValueFix(
        PsiAnnotationMemberValue value,
        PsiType expectedType
    );

    public abstract LocalQuickFix addMethodQualifierFix(PsiMethodCallExpression methodCall);

    public abstract LocalQuickFix createWrapWithAdapterFix(@Nullable PsiType type, PsiExpression expression);

    public abstract LocalQuickFix createWrapWithOptionalFix(@Nullable PsiType type, PsiExpression expression);

    @Nullable
    public abstract LocalQuickFix createNotIterableForEachLoopFix(PsiExpression expression);

    public abstract List<LocalQuickFix> createAddAnnotationAttributeNameFixes(PsiNameValuePair pair);

    public abstract LocalQuickFix createCollectionToArrayFix(
        PsiExpression collectionExpression,
        PsiArrayType arrayType
    );

    public abstract LocalQuickFix createInsertMethodCallFix(PsiMethodCallExpression call, PsiMethod method);

    public abstract LocalQuickFix createAccessStaticViaInstanceFix(
        PsiReferenceExpression methodRef,
        JavaResolveResult result
    );

    public abstract LocalQuickFix createWrapStringWithFileFix(@Nullable PsiType type, PsiExpression expression);

    public abstract LocalQuickFix createAddMissingEnumBranchesFix(PsiSwitchBlock switchBlock, Set<String> missingCases);

    public abstract LocalQuickFix createAddSwitchDefaultFix(PsiSwitchBlock switchBlock, LocalizeValue message);

    public abstract LocalQuickFix createWrapSwitchRuleStatementsIntoBlockFix(PsiSwitchLabeledRuleStatement rule);

    @Deprecated
    @DeprecationInfo("Use #fixModifiers()...#build()")
    @RequiredReadAction
    public LocalQuickFix createModifierListFix(
        PsiModifierList modifierList,
        @PsiModifier.ModifierConstant String modifier,
        boolean shouldHave,
        boolean showContainingClass
    ) {
        ModifierFixBuilder builder = createModifierFixBuilder(modifierList).toggle(modifier, shouldHave);
        if (showContainingClass) {
            builder.showContainingClass();
        }
        return builder.create();
    }

    @Deprecated
    @DeprecationInfo("Use #fixModifiers()...#build()")
    @RequiredReadAction
    public LocalQuickFix createModifierListFix(
        PsiModifierListOwner owner,
        @PsiModifier.ModifierConstant String modifier,
        boolean shouldHave,
        boolean showContainingClass
    ) {
        ModifierFixBuilder builder = createModifierFixBuilder(owner).toggle(modifier, shouldHave);
        if (showContainingClass) {
            builder.showContainingClass();
        }
        return builder.create();
    }
}