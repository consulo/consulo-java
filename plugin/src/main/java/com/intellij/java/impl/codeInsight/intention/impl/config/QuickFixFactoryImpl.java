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
package com.intellij.java.impl.codeInsight.intention.impl.config;

import com.intellij.java.analysis.codeInsight.intention.QuickFixFactory;
import com.intellij.java.analysis.impl.codeInsight.daemon.impl.analysis.IncreaseLanguageLevelFix;
import com.intellij.java.analysis.impl.codeInsight.daemon.impl.quickfix.*;
import com.intellij.java.analysis.impl.codeInsight.daemon.impl.quickfix.WrapLongWithMathToIntExactFix;
import com.intellij.java.analysis.impl.codeInsight.quickfix.SetupJDKFix;
import com.intellij.java.analysis.impl.codeInspection.deadCode.UnusedDeclarationInspectionBase;
import com.intellij.java.analysis.impl.codeInspection.ex.EntryPointsManagerBase;
import com.intellij.java.analysis.impl.codeInspection.unusedSymbol.UnusedSymbolLocalInspectionBase;
import com.intellij.java.impl.codeInsight.daemon.impl.quickfix.*;
import com.intellij.java.impl.codeInsight.daemon.impl.quickfix.ConvertToStringLiteralFix;
import com.intellij.java.impl.codeInsight.daemon.quickFix.CreateClassOrPackageFix;
import com.intellij.java.impl.codeInsight.daemon.quickFix.CreateFieldOrPropertyFix;
import com.intellij.java.impl.codeInsight.intention.impl.ReplaceAssignmentWithComparisonFix;
import com.intellij.java.impl.codeInspection.util.SpecialAnnotationsUtil;
import com.intellij.java.impl.ig.fixes.CreateDefaultBranchFix;
import com.intellij.java.impl.ig.fixes.CreateMissingSwitchBranchesFix;
import com.intellij.java.language.LanguageLevel;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.ClassKind;
import com.intellij.java.language.psi.util.InheritanceUtil;
import com.intellij.java.language.psi.util.PropertyMemberType;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ServiceImpl;
import consulo.document.Document;
import consulo.document.util.TextRange;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.ast.IElementType;
import consulo.language.editor.AutoImportHelper;
import consulo.language.editor.CodeInsightSettings;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.impl.intention.RenameFileFix;
import consulo.language.editor.inspection.*;
import consulo.language.editor.inspection.scheme.InspectionProfile;
import consulo.language.editor.inspection.scheme.InspectionProjectProfileManager;
import consulo.language.editor.intention.*;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.rawHighlight.HighlightDisplayKey;
import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.language.editor.rawHighlight.HighlightInfoType;
import consulo.language.editor.refactoring.rename.RenameElementFix;
import consulo.language.psi.*;
import consulo.language.util.AttachmentFactoryUtil;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.module.Module;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.undoRedo.ProjectUndoManager;
import consulo.undoRedo.UndoManager;
import consulo.undoRedo.util.UndoUtil;
import consulo.util.lang.Comparing;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.util.*;

/**
 * @author cdr
 */
@Singleton
@ServiceImpl
public class QuickFixFactoryImpl extends QuickFixFactory {
    private final class ModifierFixBuilderImpl implements ModifierFixBuilder {
        private final PsiModifierList myModifierList;
        private final PsiModifierListOwner myOwner;
        private @PsiModifier.ModifierConstant String myModifier = null;
        private boolean myShouldHave;
        private boolean myShowContainingClass;

        public ModifierFixBuilderImpl(PsiModifierListOwner owner) {
            myModifierList = null;
            myOwner = owner;
        }

        public ModifierFixBuilderImpl(PsiModifierList modifierList) {
            myModifierList = modifierList;
            myOwner = null;
        }

        @Override
        public ModifierFixBuilder add(@PsiModifier.ModifierConstant String modifier) {
            return toggle(modifier, true);
        }

        @Override
        public ModifierFixBuilder remove(@PsiModifier.ModifierConstant String modifier) {
            return toggle(modifier, false);
        }

        @Override
        public ModifierFixBuilder toggle(@PsiModifier.ModifierConstant String modifier, boolean shouldHave) {
            if (myModifier != null) {
                throw new IllegalStateException();
            }
            myModifier = modifier;
            myShouldHave = shouldHave;
            return this;
        }

        @Override
        public ModifierFixBuilder showContainingClass() {
            if (myShowContainingClass) {
                throw new IllegalStateException();
            }
            myShowContainingClass = true;
            return this;
        }

        @Override
        @RequiredReadAction
        public LocalQuickFix create() {
            if (myModifier == null) {
                throw new IllegalStateException("Should have called add/remove/toggle() to specify modifier");
            }
            if (myOwner != null) {
                return new ModifierFix(myOwner, myModifier, myShouldHave, myShowContainingClass);
            }
            else {
                assert myModifierList != null;
                return new ModifierFix(myModifierList, myModifier, myShouldHave, myShowContainingClass);
            }
        }
    }

    private static final Logger LOG = Logger.getInstance(QuickFixFactoryImpl.class);

    @Override
    public ModifierFixBuilder createModifierFixBuilder(PsiModifierList modifierList) {
        return new ModifierFixBuilderImpl(modifierList);
    }

    @Override
    public ModifierFixBuilder createModifierFixBuilder(PsiModifierListOwner owner) {
        return new ModifierFixBuilderImpl(owner);
    }

    @Override
    public LocalQuickFix createMethodReturnFix(
        PsiMethod method,
        PsiType toReturn,
        boolean fixWholeHierarchy
    ) {
        return new MethodReturnTypeFix(method, toReturn, fixWholeHierarchy);
    }

    @Override
    public LocalQuickFix createAddMethodFix(PsiMethod method, PsiClass toClass) {
        return new AddMethodFix(method, toClass);
    }

    @Override
    public LocalQuickFix createAddMethodFix(
        String methodText,
        PsiClass toClass,
        String... exceptions
    ) {
        return new AddMethodFix(methodText, toClass, exceptions);
    }

    @Override
    public LocalQuickFix createImplementMethodsFix(PsiClass aClass) {
        return new ImplementMethodsFix(aClass);
    }

    @Override
    public LocalQuickFix createImplementMethodsFix(PsiElement psiElement) {
        return new ImplementMethodsFix(psiElement);
    }

    @Override
    public LocalQuickFix createAssignmentToComparisonFix(PsiAssignmentExpression expr) {
        return new ReplaceAssignmentWithComparisonFix(expr);
    }

    @Override
    public LocalQuickFixOnPsiElement createMethodThrowsFix(
        PsiMethod method,
        PsiClassType exceptionClass,
        boolean shouldThrow,
        boolean showContainingClass
    ) {
        return new MethodThrowsFix(method, exceptionClass, shouldThrow, showContainingClass);
    }

    @Override
    public LocalQuickFix createAddDefaultConstructorFix(PsiClass aClass) {
        return new AddDefaultConstructorFix(aClass);
    }

    @Override
    @RequiredReadAction
    public LocalQuickFix createAddConstructorFix(PsiClass aClass, String modifier) {
        return aClass.getName() != null ? new AddDefaultConstructorFix(aClass, modifier) : null;
    }

    @Override
    public LocalQuickFix createMethodParameterTypeFix(
        PsiMethod method,
        int index,
        PsiType newType,
        boolean fixWholeHierarchy
    ) {
        return new MethodParameterFix(method, newType, index, fixWholeHierarchy);
    }

    @Override
    public LocalQuickFix createMakeClassInterfaceFix(PsiClass aClass) {
        return new MakeClassInterfaceFix(aClass, true);
    }

    @Override
    public LocalQuickFix createMakeClassInterfaceFix(PsiClass aClass, boolean makeInterface) {
        return new MakeClassInterfaceFix(aClass, makeInterface);
    }

    @Override
    public LocalQuickFix createExtendsListFix(
        PsiClass aClass,
        PsiClassType typeToExtendFrom,
        boolean toAdd
    ) {
        return new ExtendsListFix(aClass, typeToExtendFrom, toAdd);
    }

    @Override
    public LocalQuickFix createRemoveUnusedParameterFix(PsiParameter parameter) {
        return new RemoveUnusedParameterFix(parameter);
    }

    @Override
    public LocalQuickFix createRemoveUnusedVariableFix(PsiVariable variable) {
        return new RemoveUnusedVariableFix(variable);
    }

    @Override
    @Nullable
    public LocalQuickFix createCreateClassOrPackageFix(
        PsiElement context,
        String qualifiedName,
        boolean createClass,
        String superClass
    ) {
        return CreateClassOrPackageFix.createFix(qualifiedName, context, createClass ? ClassKind.CLASS : null, superClass);
    }

    @Override
    @Nullable
    public LocalQuickFix createCreateClassOrInterfaceFix(
        PsiElement context,
        String qualifiedName,
        boolean createClass,
        String superClass
    ) {
        return CreateClassOrPackageFix.createFix(qualifiedName, context, createClass ? ClassKind.CLASS : ClassKind.INTERFACE, superClass);
    }

    @Override
    public LocalQuickFix createCreateFieldOrPropertyFix(
        PsiClass aClass,
        String name,
        PsiType type,
        PropertyMemberType targetMember,
        PsiAnnotation... annotations
    ) {
        return new CreateFieldOrPropertyFix(aClass, name, type, targetMember, annotations);
    }

    @Override
    public LocalQuickFix createSetupJDKFix() {
        return SetupJDKFix.getInstance();
    }

    @Override
    public LocalQuickFix createAddExceptionToCatchFix() {
        return new AddExceptionToCatchFix();
    }

    @Override
    public LocalQuickFix createAddExceptionToThrowsFix(PsiElement element) {
        return new AddExceptionToThrowsFix(element);
    }

    @Override
    public LocalQuickFix createAddExceptionFromFieldInitializerToConstructorThrowsFix(PsiElement element) {
        return new AddExceptionFromFieldInitializerToConstructorThrowsFix(element);
    }

    @Override
    public LocalQuickFix createSurroundWithTryCatchFix(PsiElement element) {
        return new SurroundWithTryCatchFix(element);
    }

    @Override
    public LocalQuickFix createGeneralizeCatchFix(PsiElement element, PsiClassType type) {
        return new GeneralizeCatchFix(element, type);
    }

    @Override
    public LocalQuickFix createChangeToAppendFix(
        IElementType sign,
        PsiType type,
        PsiAssignmentExpression assignment
    ) {
        return new ChangeToAppendFix(sign, type, assignment);
    }

    @Override
    public LocalQuickFix createAddTypeCastFix(PsiType type, PsiExpression expression) {
        return new AddTypeCastFix(type, expression);
    }

    @Override
    public LocalQuickFix createWrapExpressionFix(PsiType type, PsiExpression expression) {
        return new WrapExpressionFix(type, expression);
    }

    @Override
    public LocalQuickFix createReuseVariableDeclarationFix(PsiLocalVariable variable) {
        return new ReuseVariableDeclarationFix(variable);
    }

    @Override
    public LocalQuickFix createConvertToStringLiteralAction() {
        return new ConvertToStringLiteralFix();
    }

    @Override
    public LocalQuickFix createDeleteCatchFix(PsiParameter parameter) {
        return new DeleteCatchFix(parameter);
    }

    @Override
    public LocalQuickFix createDeleteMultiCatchFix(PsiTypeElement element) {
        return new DeleteMultiCatchFix(element);
    }

    @Override
    public LocalQuickFix createConvertSwitchToIfIntention(PsiSwitchStatement statement) {
        return new ConvertSwitchToIfIntention(statement);
    }

    @Override
    public LocalQuickFix createNegationBroadScopeFix(PsiPrefixExpression expr) {
        return new NegationBroadScopeFix(expr);
    }

    @Override
    public LocalQuickFix createCreateFieldFromUsageFix(PsiReferenceExpression place) {
        return new CreateFieldFromUsageFix(place);
    }

    @Override
    public LocalQuickFix createReplaceWithListAccessFix(PsiArrayAccessExpression expression) {
        return new ReplaceWithListAccessFix(expression);
    }

    @Override
    public LocalQuickFix createAddNewArrayExpressionFix(PsiArrayInitializerExpression expression) {
        return new AddNewArrayExpressionFix(expression);
    }

    @Override
    public LocalQuickFix createMoveCatchUpFix(PsiCatchSection section, PsiCatchSection section1) {
        return new MoveCatchUpFix(section, section1);
    }

    @Override
    public LocalQuickFix createRenameWrongRefFix(PsiReferenceExpression ref) {
        return new RenameWrongRefFix(ref);
    }

    @Override
    public LocalQuickFix createRemoveQualifierFix(
        PsiExpression qualifier,
        PsiReferenceExpression expression,
        PsiClass resolved
    ) {
        return new RemoveQualifierFix(qualifier, expression, resolved);
    }

    @Override
    public LocalQuickFix createRemoveParameterListFix(PsiMethod parent) {
        return new RemoveParameterListFix(parent);
    }

    @Override
    public LocalQuickFix createShowModulePropertiesFix(PsiElement element) {
        return new ShowModulePropertiesFix(element);
    }

    @Override
    public LocalQuickFix createShowModulePropertiesFix(Module module) {
        return new ShowModulePropertiesFix(module);
    }

    @Override
    public LocalQuickFix createIncreaseLanguageLevelFix(LanguageLevel level) {
        return new IncreaseLanguageLevelFix(level);
    }

    @Override
    public LocalQuickFix createChangeParameterClassFix(PsiClass aClass, PsiClassType type) {
        return new ChangeParameterClassFix(aClass, type);
    }

    @Override
    public LocalQuickFix createReplaceInaccessibleFieldWithGetterSetterFix(
        PsiElement element,
        PsiMethod getter,
        boolean isSetter
    ) {
        return new ReplaceInaccessibleFieldWithGetterSetterFix(element, getter, isSetter);
    }

    @Override
    public LocalQuickFix createSurroundWithArrayFix(@Nullable PsiCall methodCall, @Nullable PsiExpression expression) {
        return new SurroundWithArrayFix(methodCall, expression);
    }

    @Override
    public LocalQuickFix createImplementAbstractClassMethodsFix(PsiElement elementToHighlight) {
        return new ImplementAbstractClassMethodsFix(elementToHighlight);
    }

    @Override
    public LocalQuickFix createMoveClassToSeparateFileFix(PsiClass aClass) {
        return new MoveClassToSeparateFileFix(aClass);
    }

    @Override
    public LocalQuickFix createRenameFileFix(String newName) {
        return new RenameFileFix(newName);
    }

    @Override
    public LocalQuickFix createRenameElementFix(PsiNamedElement element) {
        return new RenameElementFix(element);
    }

    @Override
    public LocalQuickFix createRenameElementFix(PsiNamedElement element, String newName) {
        return new RenameElementFix(element, newName);
    }

    @Override
    public LocalQuickFix createChangeExtendsToImplementsFix(PsiClass aClass, PsiClassType classToExtendFrom) {
        return new ChangeExtendsToImplementsFix(aClass, classToExtendFrom);
    }

    @Override
    public LocalQuickFix createCreateConstructorMatchingSuperFix(PsiClass aClass) {
        return new CreateConstructorMatchingSuperFix(aClass);
    }

    @Override
    public LocalQuickFix createRemoveNewQualifierFix(PsiNewExpression expression, PsiClass aClass) {
        return new RemoveNewQualifierFix(expression, aClass);
    }

    @Override
    public LocalQuickFix createSuperMethodReturnFix(PsiMethod superMethod, PsiType superMethodType) {
        return new SuperMethodReturnFix(superMethod, superMethodType);
    }

    @Override
    public LocalQuickFix createInsertNewFix(PsiMethodCallExpression call, PsiClass aClass) {
        return new InsertNewFix(call, aClass);
    }

    @Override
    public LocalQuickFix createAddMethodBodyFix(PsiMethod method) {
        return new AddMethodBodyFix(method);
    }

    @Override
    public LocalQuickFix createDeleteMethodBodyFix(PsiMethod method) {
        return new DeleteMethodBodyFix(method);
    }

    @Override
    public LocalQuickFix createInsertSuperFix(PsiMethod constructor) {
        return new InsertSuperFix(constructor);
    }

    @Override
    public LocalQuickFix createInsertThisFix(PsiMethod constructor) {
        return new InsertThisFix(constructor);
    }

    @Override
    public LocalQuickFix createChangeMethodSignatureFromUsageFix(
        PsiMethod targetMethod,
        PsiExpression[] expressions,
        PsiSubstitutor substitutor,
        PsiElement context,
        boolean changeAllUsages,
        int minUsagesNumberToShowDialog
    ) {
        return new ChangeMethodSignatureFromUsageFix(
            targetMethod,
            expressions,
            substitutor,
            context,
            changeAllUsages,
            minUsagesNumberToShowDialog
        );
    }

    @Override
    public LocalQuickFix createChangeMethodSignatureFromUsageReverseOrderFix(
        PsiMethod targetMethod,
        PsiExpression[] expressions,
        PsiSubstitutor substitutor,
        PsiElement context,
        boolean changeAllUsages,
        int minUsagesNumberToShowDialog
    ) {
        return new ChangeMethodSignatureFromUsageReverseOrderFix(
            targetMethod,
            expressions,
            substitutor,
            context,
            changeAllUsages,
            minUsagesNumberToShowDialog
        );
    }

    @Override
    public LocalQuickFix createCreateMethodFromUsageFix(PsiMethodCallExpression call) {
        return new CreateMethodFromUsageFix(call);
    }

    @Override
    public LocalQuickFix createCreateMethodFromUsageFix(PsiMethodReferenceExpression methodReferenceExpression) {
        return new CreateMethodFromMethodReferenceFix(methodReferenceExpression);
    }

    @Override
    public LocalQuickFix createCreateAbstractMethodFromUsageFix(PsiMethodCallExpression call) {
        return new CreateAbstractMethodFromUsageFix(call);
    }

    @Override
    public LocalQuickFix createCreatePropertyFromUsageFix(PsiMethodCallExpression call) {
        return new CreatePropertyFromUsageFix(call);
    }

    @Override
    public LocalQuickFix createCreateConstructorFromSuperFix(PsiMethodCallExpression call) {
        return new CreateConstructorFromSuperFix(call);
    }

    @Override
    public LocalQuickFix createCreateConstructorFromThisFix(PsiMethodCallExpression call) {
        return new CreateConstructorFromThisFix(call);
    }

    @Override
    public LocalQuickFix createCreateGetterSetterPropertyFromUsageFix(PsiMethodCallExpression call) {
        return new CreateGetterSetterPropertyFromUsageFix(call);
    }

    @Override
    public LocalQuickFix createStaticImportMethodFix(PsiMethodCallExpression call) {
        return new StaticImportMethodFix(call);
    }

    @Override
    public LocalQuickFix createReplaceAddAllArrayToCollectionFix(PsiMethodCallExpression call) {
        return new ReplaceAddAllArrayToCollectionFix(call);
    }

    @Override
    public LocalQuickFix createCreateConstructorFromCallFix(PsiConstructorCall call) {
        return new CreateConstructorFromCallFix(call);
    }

    @Override
    public List<LocalQuickFix> getVariableTypeFromCallFixes(PsiMethodCallExpression call, PsiExpressionList list) {
        return VariableTypeFromCallFix.getQuickFixActions(call, list);
    }

    @Override
    public LocalQuickFix createAddReturnFix(PsiMethod method) {
        return new AddReturnFix(method);
    }

    @Override
    public LocalQuickFix createAddVariableInitializerFix(PsiVariable variable) {
        return new AddVariableInitializerFix(variable);
    }

    @Override
    public LocalQuickFix createDeferFinalAssignmentFix(PsiVariable variable, PsiReferenceExpression expression) {
        return new DeferFinalAssignmentFix(variable, expression);
    }

    @Override
    public LocalQuickFix createVariableAccessFromInnerClassFix(PsiVariable variable, PsiElement scope) {
        return new VariableAccessFromInnerClassFix(variable, scope);
    }

    @Override
    public LocalQuickFix createCreateConstructorParameterFromFieldFix(PsiField field) {
        return new CreateConstructorParameterFromFieldFix(field);
    }

    @Override
    public LocalQuickFix createInitializeFinalFieldInConstructorFix(PsiField field) {
        return new InitializeFinalFieldInConstructorFix(field);
    }

    @Override
    public LocalQuickFix createRemoveTypeArgumentsFix(PsiElement variable) {
        return new RemoveTypeArgumentsFix(variable);
    }

    @Override
    public LocalQuickFix createChangeClassSignatureFromUsageFix(
        PsiClass owner,
        PsiReferenceParameterList parameterList
    ) {
        return new ChangeClassSignatureFromUsageFix(owner, parameterList);
    }

    @Override
    public LocalQuickFix createReplacePrimitiveWithBoxedTypeAction(
        PsiTypeElement element,
        String typeName,
        String boxedTypeName
    ) {
        return new ReplacePrimitiveWithBoxedTypeAction(element, typeName, boxedTypeName);
    }

    @Override
    public LocalQuickFix createMakeVarargParameterLastFix(PsiParameter parameter) {
        return new MakeVarargParameterLastFix(parameter);
    }

    @Override
    public LocalQuickFix createMoveBoundClassToFrontFix(PsiClass aClass, PsiClassType type) {
        return new MoveBoundClassToFrontFix(aClass, type);
    }

    @Override
    public void registerPullAsAbstractUpFixes(PsiMethod method, QuickFixActionRegistrar registrar) {
        PullAsAbstractUpFix.registerQuickFix(method, registrar);
    }

    @Override
    public LocalQuickFix createCreateAnnotationMethodFromUsageFix(PsiNameValuePair pair) {
        return new CreateAnnotationMethodFromUsageFix(pair);
    }

    @Override
    public LocalQuickFix createOptimizeImportsFix(final boolean onTheFly) {
        final OptimizeImportsFix fix = new OptimizeImportsFix();

        return new LocalQuickFix() {
            @Override
            public LocalizeValue getName() {
                return fix.getName();
            }

            @Override
            @RequiredReadAction
            public boolean isAvailable(ProblemDescriptor descriptor) {
                return (!onTheFly || timeToOptimizeImports(descriptor.getFile())) && fix.isAvailable(descriptor);
            }

            @Override
            public void applyFix(Project project, ProblemDescriptor descriptor) {
                invokeOnTheFlyImportOptimizer(() -> fix.applyFix(project, descriptor), descriptor.getFile());
            }

            @Override
            @RequiredReadAction
            public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
                return fix.generatePreview(project, previewDescriptor);
            }

            @Override
            public boolean startInWriteAction() {
                return fix.startInWriteAction();
            }
        };
    }

    @Override
    public void registerFixesForUnusedParameter(PsiParameter parameter, Object highlightInfo) {
        Project myProject = parameter.getProject();
        InspectionProfile profile = InspectionProjectProfileManager.getInstance(myProject).getInspectionProfile();
        UnusedDeclarationInspectionBase unusedParametersInspection =
            (UnusedDeclarationInspectionBase)profile.getUnwrappedTool(UnusedSymbolLocalInspectionBase.SHORT_NAME, parameter);
        LOG.assertTrue(parameter.getApplication().isUnitTestMode() || unusedParametersInspection != null);
        List<LocalQuickFix> options = new ArrayList<>();
        HighlightDisplayKey myUnusedSymbolKey = HighlightDisplayKey.find(UnusedSymbolLocalInspectionBase.SHORT_NAME);
        options.addAll(IntentionManager.getInstance().getStandardIntentionOptions(myUnusedSymbolKey, parameter));
        if (unusedParametersInspection != null) {
            SuppressQuickFix[] batchSuppressActions = unusedParametersInspection.getBatchSuppressActions(parameter);
            Collections.addAll(options, SuppressIntentionActionFromFix.convertBatchToSuppressIntentionActions(batchSuppressActions));
        }
        //need suppress from Unused Parameters but settings from Unused Symbol
        QuickFixAction.registerQuickFixAction(
            (HighlightInfo)highlightInfo,
            new SafeDeleteFix(parameter),
            options,
            unusedParametersInspection.getDisplayName()
        );
    }

    @Override
    public LocalQuickFix createAddToDependencyInjectionAnnotationsFix(
        Project project,
        String qualifiedName,
        String element
    ) {
        EntryPointsManagerBase entryPointsManager = EntryPointsManagerBase.getInstance(project);
        return SpecialAnnotationsUtil.createAddToSpecialAnnotationsListIntentionAction(
            JavaQuickFixLocalize.fixUnusedSymbolInjectionText(element, qualifiedName),
            JavaQuickFixLocalize.fixUnusedSymbolInjectionFamily(),
            entryPointsManager.ADDITIONAL_ANNOTATIONS,
            qualifiedName
        );
    }

    @Override
    public LocalQuickFix createAddToImplicitlyWrittenFieldsFix(Project project, String qualifiedName) {
        EntryPointsManagerBase entryPointsManagerBase = EntryPointsManagerBase.getInstance(project);
        return entryPointsManagerBase.new AddImplicitlyWriteAnnotation(qualifiedName);
    }

    @Override
    public LocalQuickFix createCreateGetterOrSetterFix(boolean createGetter, boolean createSetter, PsiField field) {
        return new CreateGetterOrSetterFix(createGetter, createSetter, field);
    }

    @Override
    public LocalQuickFix createRenameToIgnoredFix(PsiNamedElement namedElement) {
        return new RenameToIgnoredFix(namedElement);
    }

    @Override
    public LocalQuickFix createEnableOptimizeImportsOnTheFlyFix() {
        return new EnableOptimizeImportsOnTheFlyFix();
    }

    @Override
    public LocalQuickFix createDeleteFix(PsiElement element) {
        return new DeleteElementFix(element);
    }

    public LocalQuickFix createDeleteFix(PsiElement element, LocalizeValue text) {
        return new DeleteElementFix(element, text);
    }

    @Override
    public LocalQuickFix createSafeDeleteFix(PsiElement element) {
        return new SafeDeleteFix(element);
    }

    @Nullable
    @Override
    @RequiredReadAction
    public List<LocalQuickFix> registerOrderEntryFixes(PsiReference reference) {
        return OrderEntryFix.registerFixes(reference);
    }

    private static void invokeOnTheFlyImportOptimizer(Runnable runnable, PsiFile file) {
        Project project = file.getProject();
        Document document = PsiDocumentManager.getInstance(project).getDocument(file);
        if (document == null) {
            return;
        }
        long stamp = document.getModificationStamp();
        DumbService.getInstance(file.getProject()).smartInvokeLater(() -> {
            if (project.isDisposed() || document.getModificationStamp() != stamp) {
                return;
            }
            //no need to optimize imports on the fly during undo/redo
            UndoManager undoManager = ProjectUndoManager.getInstance(project);
            if (undoManager.isUndoInProgress() || undoManager.isRedoInProgress()) {
                return;
            }
            PsiDocumentManager.getInstance(project).commitAllDocuments();
            String beforeText = file.getText();
            long oldStamp = document.getModificationStamp();
            UndoUtil.writeInRunUndoTransparentAction(runnable);
            if (oldStamp != document.getModificationStamp()) {
                String afterText = file.getText();
                if (Comparing.strEqual(beforeText, afterText)) {
                    LOG.error(
                        "Import optimizer hasn't optimized any imports",
                        file.getViewProvider().getVirtualFile().getPath(),
                        AttachmentFactoryUtil.createAttachment(file.getViewProvider().getVirtualFile())
                    );
                }
            }
        });
    }

    @Override
    public LocalQuickFix createAddMissingRequiredAnnotationParametersFix(
        PsiAnnotation annotation,
        PsiMethod[] annotationMethods,
        Collection<String> missedElements
    ) {
        return new AddMissingRequiredAnnotationParametersFix(annotation, annotationMethods, missedElements);
    }

    @Override
    public LocalQuickFix createSurroundWithQuotesAnnotationParameterValueFix(
        PsiAnnotationMemberValue value,
        PsiType expectedType
    ) {
        return new SurroundWithQuotesAnnotationParameterValueFix(value, expectedType);
    }

    @Override
    public LocalQuickFix addMethodQualifierFix(PsiMethodCallExpression methodCall) {
        return new AddMethodQualifierFix(methodCall);
    }

    @Override
    public LocalQuickFix createWrapWithAdapterFix(@Nullable PsiType type, PsiExpression expression) {
        return new WrapLongWithMathToIntExactFix(type, expression);
    }

    @Override
    public LocalQuickFix createWrapWithOptionalFix(@Nullable PsiType type, PsiExpression expression) {
        return WrapObjectWithOptionalOfNullableFix.createFix(type, expression);
    }

    @Nullable
    @Override
    public LocalQuickFix createNotIterableForEachLoopFix(PsiExpression expression) {
        PsiElement parent = expression.getParent();
        if (parent instanceof PsiForeachStatement) {
            PsiType type = expression.getType();
            if (InheritanceUtil.isInheritor(type, CommonClassNames.JAVA_UTIL_ITERATOR)) {
                return new ReplaceIteratorForEachLoopWithIteratorForLoopFix((PsiForeachStatement)parent);
            }
        }
        return null;
    }

    @Override
    public List<LocalQuickFix> createAddAnnotationAttributeNameFixes(PsiNameValuePair pair) {
        return AddAnnotationAttributeNameFix.createFixes(pair);
    }

    @RequiredReadAction
    private static boolean timeToOptimizeImports(PsiFile file) {
        if (!CodeInsightSettings.getInstance().OPTIMIZE_IMPORTS_ON_THE_FLY) {
            return false;
        }

        Project project = file.getProject();
        DaemonCodeAnalyzer codeAnalyzer = DaemonCodeAnalyzer.getInstance(project);
        // dont optimize out imports in JSP since it can be included in other JSP
        if (!codeAnalyzer.isHighlightingAvailable(file) || !(file instanceof PsiJavaFile) || file instanceof ServerPageFile) {
            return false;
        }

        if (!codeAnalyzer.isErrorAnalyzingFinished(file)) {
            return false;
        }
        boolean errors = containsErrorsPreventingOptimize(file);

        return !errors && AutoImportHelper.getInstance(project).canChangeFileSilently(file);
    }

    @RequiredReadAction
    private static boolean containsErrorsPreventingOptimize(PsiFile file) {
        Document document = PsiDocumentManager.getInstance(file.getProject()).getDocument(file);
        if (document == null) {
            return true;
        }
        // ignore unresolved imports errors
        PsiImportList importList = ((PsiJavaFile)file).getImportList();
        TextRange importsRange = importList == null ? TextRange.EMPTY_RANGE : importList.getTextRange();
        boolean hasErrorsExceptUnresolvedImports = !DaemonCodeAnalyzer.processHighlights(
            document,
            file.getProject(),
            HighlightSeverity.ERROR,
            0,
            document.getTextLength(),
            error -> {
                int infoStart = error.getActualStartOffset();
                int infoEnd = error.getActualEndOffset();

                return importsRange.containsRange(infoStart, infoEnd) && error.getType().equals(HighlightInfoType.WRONG_REF);
            }
        );

        return hasErrorsExceptUnresolvedImports;
    }

    @Override
    public LocalQuickFix createCollectionToArrayFix(PsiExpression collectionExpression, PsiArrayType arrayType) {
        return new ConvertCollectionToArrayFix(collectionExpression, arrayType);
    }

    @Override
    public LocalQuickFix createInsertMethodCallFix(PsiMethodCallExpression call, PsiMethod method) {
        return new InsertMethodCallFix(call, method);
    }

    @Override
    public LocalQuickFix createAccessStaticViaInstanceFix(
        PsiReferenceExpression methodRef,
        JavaResolveResult result
    ) {
        return new AccessStaticViaInstanceFix(methodRef, result, true);
    }

    @Override
    public LocalQuickFix createWrapStringWithFileFix(@Nullable PsiType type, PsiExpression expression) {
        return new WrapStringWithFileFix(type, expression);
    }

    @Override
    public LocalQuickFix createAddMissingEnumBranchesFix(PsiSwitchBlock switchBlock, Set<String> missingCases) {
        return new CreateMissingSwitchBranchesFix(switchBlock, missingCases);
    }

    @Override
    public LocalQuickFix createAddSwitchDefaultFix(PsiSwitchBlock switchBlock, LocalizeValue message) {
        return new CreateDefaultBranchFix(switchBlock, message);
    }

    @Override
    public LocalQuickFix createWrapSwitchRuleStatementsIntoBlockFix(PsiSwitchLabeledRuleStatement rule) {
        return new WrapSwitchRuleStatementsIntoBlockFix(rule);
    }

    @Override
    public LocalQuickFix createDeleteSideEffectAwareFix(PsiExpressionStatement statement) {
        return new DeleteSideEffectsAwareFix(statement, statement.getExpression());
    }
}
