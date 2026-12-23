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
package com.intellij.java.impl.refactoring.memberPushDown;

import com.intellij.java.impl.codeInsight.generation.GenerateMembersUtil;
import com.intellij.java.impl.codeInsight.generation.OverrideImplementUtil;
import com.intellij.java.impl.codeInsight.intention.impl.CreateClassDialog;
import com.intellij.java.impl.codeInsight.intention.impl.CreateSubclassAction;
import com.intellij.java.impl.refactoring.inline.InlineMethodProcessor;
import com.intellij.java.impl.refactoring.listeners.JavaRefactoringListenerManager;
import com.intellij.java.impl.refactoring.listeners.impl.JavaRefactoringListenerManagerImpl;
import com.intellij.java.impl.refactoring.util.RefactoringUtil;
import com.intellij.java.impl.refactoring.util.classMembers.MemberInfo;
import com.intellij.java.indexing.search.searches.ClassInheritorsSearch;
import com.intellij.java.indexing.search.searches.FunctionalExpressionSearch;
import com.intellij.java.language.JavaFeature;
import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.codeInsight.AnnotationUtil;
import com.intellij.java.language.impl.codeInsight.ChangeContextUtil;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.javadoc.PsiDocComment;
import com.intellij.java.language.psi.util.InheritanceUtil;
import com.intellij.java.language.psi.util.MethodSignatureUtil;
import com.intellij.java.language.psi.util.PsiUtil;
import com.intellij.java.language.psi.util.TypeConversionUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.localize.JavaLocalize;
import consulo.java.localize.JavaRefactoringLocalize;
import consulo.language.Language;
import consulo.language.editor.refactoring.classMember.MemberInfoBase;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.memberPushDown.NewSubClassData;
import consulo.language.editor.refactoring.memberPushDown.PushDownData;
import consulo.language.editor.refactoring.memberPushDown.PushDownDelegate;
import consulo.language.editor.ui.util.DocCommentPolicy;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiReference;
import consulo.language.psi.scope.LocalSearchScope;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.ui.MessageBoxes;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.collection.MultiMap;
import consulo.util.dataholder.Key;
import consulo.util.lang.StringUtil;
import consulo.util.lang.ThreeState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

@ExtensionImpl
public class JavaPushDownDelegate extends PushDownDelegate<MemberInfo, PsiMember> {
    public static final Key<Boolean> REMOVE_QUALIFIER_KEY = Key.create("REMOVE_QUALIFIER_KEY");
    public static final Key<PsiClass> REPLACE_QUALIFIER_KEY = Key.create("REPLACE_QUALIFIER_KEY");

    private static final Logger LOG = Logger.getInstance(JavaPushDownDelegate.class);

    @Override
    public Language getLanguage() {
        return JavaLanguage.INSTANCE;
    }

    @Override
    public boolean isApplicableForSource(PsiElement sourceClass) {
        return sourceClass.getLanguage().isKindOf(JavaLanguage.INSTANCE);
    }

    @Override
    @RequiredReadAction
    public List<PsiElement> findInheritors(PushDownData<MemberInfo, PsiMember> pushDownData) {
        List<PsiElement> result = new ArrayList<>();
        PsiClass aClass = (PsiClass) pushDownData.getSourceClass();
        ClassInheritorsSearch.search(aClass, false).forEach(iClass -> {
            result.add(iClass);
            return true;
        });

        PsiMethod interfaceMethod = LambdaUtil.getFunctionalInterfaceMethod(aClass);
        if (interfaceMethod != null) {
            for (MemberInfo info : pushDownData.getMembersToMove()) {
                if (interfaceMethod == info.getMember()) {
                    FunctionalExpressionSearch.search(aClass).forEach(expression -> {
                        result.add(expression);
                        return true;
                    });
                    break;
                }
            }
        }
        return result;
    }

    @Override
    @RequiredReadAction
    public void checkSourceClassConflicts(PushDownData<MemberInfo, PsiMember> pushDownData, MultiMap<PsiElement, LocalizeValue> conflicts) {
        List<MemberInfo> toMove = pushDownData.getMembersToMove();
        new PushDownConflicts((PsiClass) pushDownData.getSourceClass(), toMove.toArray(new MemberInfo[0]), conflicts).checkSourceClassConflicts();
    }

    @Override
    @RequiredReadAction
    public void checkTargetClassConflicts(
        @Nullable PsiElement targetClass,
        PushDownData<MemberInfo, PsiMember> pushDownData,
        MultiMap<PsiElement, LocalizeValue> conflicts,
        @Nullable NewSubClassData subClassData
    ) {
        List<MemberInfo> toMove = pushDownData.getMembersToMove();
        PsiElement context = targetClass;
        if (context == null && subClassData != null && subClassData.getContext() instanceof PsiElement newClassContext) {
            context = newClassContext;
        }
        if (targetClass instanceof PsiAnonymousClass && toMove.stream().map(MemberInfoBase::getOverrides).anyMatch(Objects::nonNull)) {
            conflicts.putValue(targetClass, JavaLocalize.pushDownAnonymousConflict());
        }
        new PushDownConflicts((PsiClass) pushDownData.getSourceClass(), toMove.toArray(new MemberInfo[0]), conflicts)
            .checkTargetClassConflicts(targetClass, context);
    }

    @Override
    @RequiredUIAccess
    protected CompletableFuture<@Nullable NewSubClassData> preprocessNoInheritorsFoundAsync(
        PsiElement sourceClass,
        LocalizeValue conflictDialogTitle
    ) {
        PsiClass aClass = (PsiClass) sourceClass;
        PsiFile containingFile = aClass.getContainingFile();
        boolean defaultPackage = StringUtil.isEmptyOrSpaces(containingFile instanceof PsiClassOwner classOwner ? classOwner.getPackageName() : "");
        if (aClass.isEnum() || aClass.hasModifierProperty(PsiModifier.FINAL) || defaultPackage) {
            LocalizeValue message = defaultPackage
                ? JavaRefactoringLocalize.pushDownNoInheritorsClassWarningText(aClass.getQualifiedName())
                : JavaRefactoringLocalize.pushDownNoInheritorsFinalClassWarningText(aClass.getQualifiedName());
            LocalizeValue text = aClass.isEnum()
                ? JavaRefactoringLocalize.pushDownEnumNoConstantsWarningText(aClass.getQualifiedName())
                : message;
            return MessageBoxes.okCancel()
                .asWarning()
                .title(conflictDialogTitle)
                .text(JavaRefactoringLocalize.pushDownDeleteWarningText(text))
                .showAsync(aClass.getProject())
                .thenApply(ok -> Boolean.TRUE.equals(ok) ? null : NewSubClassData.ABORT_REFACTORING);
        }

        LocalizeValue noInheritors = aClass.isInterface()
            ? RefactoringLocalize.interface0DoesNotHaveInheritors(aClass.getQualifiedName())
            : RefactoringLocalize.class0DoesNotHaveInheritors(aClass.getQualifiedName());
        return MessageBoxes.yesNoCancel()
            .asWarning()
            .title(conflictDialogTitle)
            .text(LocalizeValue.join("\n", noInheritors, RefactoringLocalize.pushDownWillDeleteMembers()))
            .showAsync(aClass.getProject())
            .thenApply(answer -> {
                if (answer == ThreeState.YES) {
                    // the class creation dialog is still Swing
                    CreateClassDialog classDialog = CreateSubclassAction.chooseSubclassToCreate(aClass);
                    return classDialog != null
                        ? new NewSubClassData(classDialog.getTargetDirectory(), classDialog.getClassName())
                        : NewSubClassData.ABORT_REFACTORING;
                }
                return answer == ThreeState.NO ? null : NewSubClassData.ABORT_REFACTORING;
            });
    }

    @Override
    @RequiredReadAction
    public void prepareToPush(PushDownData<MemberInfo, PsiMember> pushDownData) {
        Set<PsiMember> movedMembers = new HashSet<>();
        for (MemberInfoBase<? extends PsiElement> memberInfo : pushDownData.getMembersToMove()) {
            movedMembers.add((PsiMember) memberInfo.getMember());
        }

        PsiClass sourceClass = (PsiClass) pushDownData.getSourceClass();
        for (MemberInfoBase<? extends PsiElement> memberInfo : pushDownData.getMembersToMove()) {
            PsiElement member = memberInfo.getMember();
            member.accept(new JavaRecursiveElementVisitor() {
                @Override
                public void visitThisExpression(PsiThisExpression expression) {
                    encodeRef(sourceClass, null, movedMembers, expression, expression);
                    super.visitThisExpression(expression);
                }

                @Override
                public void visitReferenceElement(PsiJavaCodeReferenceElement referenceElement) {
                    encodeRef(sourceClass, referenceElement, movedMembers, referenceElement);
                    super.visitReferenceElement(referenceElement);
                }

                @Override
                public void visitNewExpression(PsiNewExpression expression) {
                    PsiJavaCodeReferenceElement classReference = expression.getClassReference();
                    if (classReference != null) {
                        encodeRef(sourceClass, classReference, movedMembers, expression);
                    }
                    super.visitNewExpression(expression);
                }

                @Override
                public void visitTypeElement(PsiTypeElement type) {
                    PsiJavaCodeReferenceElement referenceElement = type.getInnermostComponentReferenceElement();
                    if (referenceElement != null) {
                        encodeRef(sourceClass, referenceElement, movedMembers, type);
                    }
                    super.visitTypeElement(type);
                }
            });
            ChangeContextUtil.encodeContextInfo(member, false);
        }
    }

    @Override
    @RequiredWriteAction
    public void pushDownToClass(PsiElement targetElement, PushDownData<MemberInfo, PsiMember> pushDownData) {
        PsiElementFactory factory = JavaPsiFacade.getElementFactory(pushDownData.getSourceClass().getProject());
        if (!(targetElement instanceof PsiClass targetClass)) {
            return;
        }
        PsiClass sourceClass = (PsiClass) pushDownData.getSourceClass();
        PsiSubstitutor substitutor = TypeConversionUtil.getSuperClassSubstitutor(sourceClass, targetClass, PsiSubstitutor.EMPTY);
        for (MemberInfo memberInfo : pushDownData.getMembersToMove()) {
            PsiMember member = memberInfo.getMember();
            List<PsiReference> refsToRebind = new ArrayList<>();
            PsiModifierList list = member.getModifierList();
            LOG.assertTrue(list != null);
            if (list.hasModifierProperty(PsiModifier.STATIC) && !PsiUtil.isLocalOrAnonymousClass(targetClass)) {
                for (PsiReference reference : ReferencesSearch.search(member).findAll()) {
                    PsiElement element = reference.getElement();
                    if (element instanceof PsiReferenceExpression referenceExpression) {
                        PsiExpression qualifierExpression = referenceExpression.getQualifierExpression();
                        if (qualifierExpression == null) {
                            continue;
                        }
                        if (qualifierExpression instanceof PsiReferenceExpression qualifierRef) {
                            PsiElement resolve = qualifierRef.resolve();
                            if (!(resolve instanceof PsiClass) || resolve != sourceClass) {
                                continue;
                            }
                            if (pushDownData.preserveExternalLinks() && !PsiTreeUtil.isAncestor(targetElement, element, false)) {
                                continue;
                            }
                            PsiClass inheritor = InheritanceUtil.findEnclosingInstanceInScope(sourceClass, element, aClass -> true, false);
                            if (inheritor != null && inheritor != targetClass) {
                                //usages in other targets should be updated on corresponding turns
                                continue;
                            }
                        }
                    }
                    refsToRebind.add(reference);
                }
            }
            if (member instanceof PsiField field) {
                field.normalizeDeclaration();
            }

            member = (PsiMember) member.copy();
            RefactoringUtil.renameConflictingTypeParameters(member, targetClass);
            RefactoringUtil.replaceMovedMemberTypeParameters(member, PsiUtil.typeParametersIterable(sourceClass), substitutor, factory);
            PsiMember newMember = null;
            if (member instanceof PsiField) {
                if (sourceClass.isInterface() && !targetClass.isInterface()) {
                    PsiUtil.setModifierProperty(member, PsiModifier.PUBLIC, true);
                    PsiUtil.setModifierProperty(member, PsiModifier.STATIC, true);
                    PsiUtil.setModifierProperty(member, PsiModifier.FINAL, true);
                }
                newMember = (PsiMember) targetClass.add(member);
            }
            else if (member instanceof PsiMethod method) {
                PsiMethod methodBySignature = MethodSignatureUtil.findMethodBySuperSignature(targetClass, method.getSignature(substitutor), false);
                if (methodBySignature == null) {
                    if (Arrays.stream(targetClass.findMethodsBySignature(method, true))
                        .map(PsiMember::getContainingClass)
                        .filter(Objects::nonNull)
                        .anyMatch(aClass -> aClass.isInheritor(sourceClass, true))) {
                        continue;
                    }
                    newMember = (PsiMethod) targetClass.add(method);
                    PsiMethod oldMethod = (PsiMethod) memberInfo.getMember();
                    if (sourceClass.isInterface() && !targetClass.isInterface()) {
                        PsiUtil.setModifierProperty(newMember, PsiModifier.PUBLIC, true);
                        if (oldMethod.hasModifierProperty(PsiModifier.ABSTRACT)) {
                            if (oldMethod.getBody() == null) {
                                RefactoringUtil.makeMethodAbstract(targetClass, (PsiMethod) newMember);
                            }
                        }
                        else {
                            PsiUtil.setModifierProperty(newMember, PsiModifier.DEFAULT, false);
                        }
                    }

                    if (memberInfo.isToAbstract()) {
                        if (newMember.hasModifierProperty(PsiModifier.PRIVATE)) {
                            PsiUtil.setModifierProperty(newMember, PsiModifier.PROTECTED, true);
                        }

                        pushDownData.getCommentPolicy().processNewJavaDoc(((PsiMethod) newMember).getDocComment());
                        OverrideImplementUtil.annotateOnOverrideImplement((PsiMethod) newMember, targetClass, (PsiMethod) memberInfo.getMember());
                    }
                }
                else { //abstract method: remove @Override
                    if (!memberInfo.isToAbstract()) {
                        PsiAnnotation annotation = AnnotationUtil.findAnnotation(methodBySignature, "java.lang.Override");
                        if (annotation != null && !leaveOverrideAnnotation(sourceClass, substitutor, method)) {
                            annotation.delete();
                        }
                        PsiParameter[] sourceParameters = method.getParameterList().getParameters();
                        PsiParameter[] targetParameters = methodBySignature.getParameterList().getParameters();
                        for (int i = 0; i < sourceParameters.length; i++) {
                            GenerateMembersUtil.copyAnnotations(sourceParameters[i], targetParameters[i]);
                        }
                        GenerateMembersUtil.copyAnnotations(method, methodBySignature);
                    }
                    PsiDocComment oldDocComment = method.getDocComment();
                    if (oldDocComment != null) {
                        PsiDocComment docComment = methodBySignature.getDocComment();
                        int policy = pushDownData.getCommentPolicy().getJavaDocPolicy();
                        if (policy == DocCommentPolicy.COPY || policy == DocCommentPolicy.MOVE) {
                            if (docComment != null) {
                                docComment.replace(oldDocComment);
                            }
                            else {
                                methodBySignature.getParent().addBefore(oldDocComment, methodBySignature);
                            }
                        }
                    }
                    inlineSuperCall(memberInfo, methodBySignature);
                }
            }
            else if (member instanceof PsiClass aClass) {
                if (sourceClass.isInterface() && !targetClass.isInterface()) {
                    PsiUtil.setModifierProperty(member, PsiModifier.PUBLIC, true);
                    if (!aClass.isRecord() && !aClass.isInterface() && !aClass.isEnum()) {
                        PsiUtil.setModifierProperty(member, PsiModifier.STATIC, true);
                    }
                }
                if (Boolean.FALSE.equals(memberInfo.getOverrides())) {
                    PsiClass psiClass = (PsiClass) memberInfo.getMember();
                    PsiClassType classType = null;
                    if (!targetClass.isInheritor(psiClass, false)) {
                        PsiClassType[] types = memberInfo.getSourceReferenceList().getReferencedTypes();
                        for (PsiClassType type : types) {
                            if (type.resolve() == psiClass) {
                                classType = (PsiClassType) substitutor.substitute(type);
                            }
                        }
                        PsiJavaCodeReferenceElement classRef = classType != null
                            ? factory.createReferenceElementByType(classType)
                            : factory.createClassReferenceElement(psiClass);
                        PsiReferenceList extendsImplementsList = psiClass.isInterface() && !targetClass.isInterface()
                            ? targetClass.getImplementsList()
                            : targetClass.getExtendsList();
                        if (extendsImplementsList != null) {
                            extendsImplementsList.add(classRef);
                        }
                    }
                }
                else {
                    newMember = (PsiMember) targetClass.add(member);
                }
            }
            else if (member instanceof PsiClassInitializer) {
                newMember = (PsiMember) targetClass.add(member);
            }

            if (newMember != null) {
                decodeRefs(sourceClass, newMember, targetClass);
                //rebind imports first
                refsToRebind.sort(Comparator.comparing(PsiReference::getElement, PsiUtil.BY_POSITION));
                for (PsiReference psiReference : refsToRebind) {
                    JavaCodeStyleManager.getInstance(sourceClass.getProject()).shortenClassReferences(psiReference.bindToElement(newMember));
                }
                JavaRefactoringListenerManager listenerManager = JavaRefactoringListenerManager.getInstance(newMember.getProject());
                ((JavaRefactoringListenerManagerImpl) listenerManager).fireMemberMoved(sourceClass, newMember);
            }
        }
    }

    @RequiredWriteAction
    public void inlineSuperCall(MemberInfoBase<? extends PsiElement> memberInfo, PsiMethod methodBySignature) {
        PsiMethod superMethod = (PsiMethod) memberInfo.getMember();
        PsiClass containingClass = methodBySignature.getContainingClass();
        if (containingClass != null) {
            Collection<PsiReference> superReferences = ReferencesSearch.search(superMethod, new LocalSearchScope(containingClass)).findAll();
            for (PsiReference reference : superReferences) {
                PsiElement element = reference.getElement();
                // No super method body: either native method or compilation error
                if (element instanceof PsiReferenceExpression referenceExpression && superMethod.getBody() != null) {
                    new InlineMethodProcessor(element.getProject(), superMethod, referenceExpression, null, true)
                        .inlineMethodCall(referenceExpression);
                }
            }
        }
    }

    @Override
    @RequiredWriteAction
    public void removeFromSourceClass(PushDownData<MemberInfo, PsiMember> pushDownData) {
        for (MemberInfoBase<? extends PsiElement> memberInfo : pushDownData.getMembersToMove()) {
            PsiElement member = memberInfo.getMember();

            if (member instanceof PsiField || member instanceof PsiClassInitializer) {
                member.delete();
            }
            else if (member instanceof PsiMethod method) {
                if (memberInfo.isToAbstract()) {
                    if (method.hasModifierProperty(PsiModifier.PRIVATE)) {
                        PsiUtil.setModifierProperty(method, PsiModifier.PROTECTED, true);
                    }
                    if (method.hasModifierProperty(PsiModifier.DEFAULT)) {
                        PsiUtil.setModifierProperty(method, PsiModifier.DEFAULT, false);
                    }
                    RefactoringUtil.makeMethodAbstract((PsiClass) pushDownData.getSourceClass(), method);
                    pushDownData.getCommentPolicy().processOldJavaDoc(method.getDocComment());
                }
                else {
                    member.delete();
                }
            }
            else if (member instanceof PsiClass psiClass) {
                if (Boolean.FALSE.equals(memberInfo.getOverrides())) {
                    PsiReferenceList implementsList = ((PsiClass) pushDownData.getSourceClass()).getImplementsList();
                    if (implementsList != null) {
                        RefactoringUtil.removeFromReferenceList(implementsList, psiClass);
                    }
                }
                else {
                    member.delete();
                }
            }
        }
    }

    @Override
    @RequiredReadAction
    public @Nullable PsiElement createSubClass(PsiElement aClass, NewSubClassData subClassData) {
        String className = subClassData.getNewClassName();
        if (!(subClassData.getContext() instanceof PsiDirectory directory) || className == null) {
            return null;
        }
        return CreateSubclassAction.createSubclass((PsiClass) aClass, directory, className);
    }

    @RequiredReadAction
    private static boolean leaveOverrideAnnotation(PsiClass aClass, PsiSubstitutor substitutor, PsiMethod method) {
        PsiMethod methodBySignature = MethodSignatureUtil.findMethodBySignature(aClass, method.getSignature(substitutor), false);
        if (methodBySignature == null) {
            return false;
        }
        PsiMethod[] superMethods = methodBySignature.findDeepestSuperMethods();
        if (superMethods.length == 0) {
            return false;
        }
        if (!PsiUtil.isAvailable(JavaFeature.OVERRIDE_INTERFACE, methodBySignature)) {
            for (PsiMethod psiMethod : superMethods) {
                PsiClass psiClass = psiMethod.getContainingClass();
                if (psiClass != null && psiClass.isInterface()) {
                    return false;
                }
            }
        }
        return true;
    }

    @RequiredReadAction
    private static void encodeRef(PsiClass aClass, PsiJavaCodeReferenceElement expression, Set<PsiMember> movedMembers, PsiElement toPut) {
        PsiElement resolved = expression.resolve();
        if (resolved == null) {
            return;
        }
        encodeRef(aClass, resolved, movedMembers, toPut, expression.getQualifier());
    }

    @RequiredReadAction
    private static void encodeRef(
        PsiClass aClass,
        @Nullable PsiElement resolved,
        Set<PsiMember> movedMembers,
        PsiElement toPut,
        @Nullable PsiElement qualifier
    ) {
        for (PsiMember movedMember : movedMembers) {
            if (movedMember.equals(resolved)) {
                if (qualifier == null) {
                    toPut.putCopyableUserData(REMOVE_QUALIFIER_KEY, Boolean.TRUE);
                }
                else if (qualifier instanceof PsiJavaCodeReferenceElement qualifierRef && qualifierRef.isReferenceTo(aClass)) {
                    toPut.putCopyableUserData(REPLACE_QUALIFIER_KEY, aClass);
                }
            }
            else if (movedMember instanceof PsiClass movedClass && PsiTreeUtil.getParentOfType(resolved, PsiClass.class, false) == movedClass) {
                if (qualifier instanceof PsiJavaCodeReferenceElement qualifierRef && qualifierRef.isReferenceTo(movedClass)) {
                    toPut.putCopyableUserData(REPLACE_QUALIFIER_KEY, movedClass);
                }
            }
            else if (qualifier instanceof PsiQualifiedExpression qualifiedExpression) {
                PsiJavaCodeReferenceElement qElement = qualifiedExpression.getQualifier();
                if (qElement != null && qElement.isReferenceTo(aClass)) {
                    toPut.putCopyableUserData(REPLACE_QUALIFIER_KEY, aClass);
                }
            }
        }
    }

    @RequiredWriteAction
    private static void decodeRefs(PsiClass sourceClass, PsiMember member, PsiClass targetClass) {
        PsiElementFactory factory = JavaPsiFacade.getElementFactory(sourceClass.getProject());
        member.accept(new JavaRecursiveElementWalkingVisitor() {
            @Override
            public void visitReferenceElement(PsiJavaCodeReferenceElement referenceElement) {
                decodeRef(sourceClass, referenceElement, factory, targetClass, referenceElement);
                super.visitReferenceElement(referenceElement);
            }

            @Override
            public void visitThisExpression(PsiThisExpression expression) {
                decodeRef(sourceClass, expression, factory, targetClass, expression);
                super.visitThisExpression(expression);
            }

            @Override
            public void visitNewExpression(PsiNewExpression expression) {
                PsiJavaCodeReferenceElement classReference = expression.getClassReference();
                if (classReference != null) {
                    decodeRef(sourceClass, classReference, factory, targetClass, expression);
                }
                super.visitNewExpression(expression);
            }

            @Override
            public void visitTypeElement(PsiTypeElement type) {
                PsiJavaCodeReferenceElement referenceElement = type.getInnermostComponentReferenceElement();
                if (referenceElement != null) {
                    decodeRef(sourceClass, referenceElement, factory, targetClass, type);
                }
                super.visitTypeElement(type);
            }
        });
    }

    @RequiredWriteAction
    private static void decodeRef(PsiClass sourceClass, PsiElement ref, PsiElementFactory factory, PsiClass targetClass, PsiElement toGet) {
        try {
            if (toGet.getCopyableUserData(REMOVE_QUALIFIER_KEY) != null) {
                toGet.putCopyableUserData(REMOVE_QUALIFIER_KEY, null);
                PsiElement qualifier = ref instanceof PsiJavaCodeReferenceElement refElement ? refElement.getQualifier() : ref;
                if (qualifier != null) {
                    qualifier.delete();
                }
            }
            else {
                PsiClass psiClass = toGet.getCopyableUserData(REPLACE_QUALIFIER_KEY);
                if (psiClass != null) {
                    toGet.putCopyableUserData(REPLACE_QUALIFIER_KEY, null);
                    PsiElement qualifier = ref instanceof PsiJavaCodeReferenceElement refElement ? refElement.getQualifier() : ref;
                    if (qualifier != null) {
                        if (psiClass == sourceClass) {
                            psiClass = targetClass;
                        }
                        else if (psiClass.getContainingClass() == sourceClass) {
                            psiClass = targetClass.findInnerClassByName(psiClass.getName(), false);
                            if (psiClass == null) {
                                return;
                            }
                        }

                        if (!(qualifier instanceof PsiThisExpression) && !(qualifier instanceof PsiSuperExpression)
                            && ref instanceof PsiReferenceExpression refExpr) {
                            refExpr.setQualifierExpression(factory.createReferenceExpression(psiClass));
                        }
                        else {
                            if (qualifier instanceof PsiQualifiedExpression qualifiedExpression) {
                                qualifier = qualifiedExpression.getQualifier();
                            }
                            if (qualifier != null) {
                                qualifier.replace(factory.createReferenceElementByType(factory.createType(psiClass)));
                            }
                        }
                    }
                }
            }
        }
        catch (IncorrectOperationException e) {
            LOG.error(e);
        }
    }
}
