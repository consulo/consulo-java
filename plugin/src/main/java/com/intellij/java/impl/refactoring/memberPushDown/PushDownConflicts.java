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

import com.intellij.java.impl.refactoring.util.RefactoringConflictsUtil;
import com.intellij.java.impl.refactoring.util.classMembers.ClassMemberReferencesVisitor;
import com.intellij.java.impl.refactoring.util.classMembers.MemberInfo;
import com.intellij.java.language.JavaFeature;
import com.intellij.java.language.codeInsight.AnnotationUtil;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.InheritanceUtil;
import com.intellij.java.language.psi.util.MethodSignatureUtil;
import com.intellij.java.language.psi.util.PsiUtil;
import com.intellij.java.language.psi.util.TypeConversionUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.java.localize.JavaLocalize;
import consulo.java.localize.JavaRefactoringLocalize;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.RefactoringUIUtil;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiReference;
import consulo.language.psi.scope.LocalSearchScope;
import consulo.language.psi.search.ReferencesSearch;
import consulo.localize.LocalizeValue;
import consulo.util.collection.MultiMap;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

public class PushDownConflicts {
    private final PsiClass myClass;
    private final Set<PsiMember> myMovedMembers;
    private final Set<PsiMethod> myAbstractMembers;
    private final MultiMap<PsiElement, LocalizeValue> myConflicts;

    public PushDownConflicts(PsiClass aClass, MemberInfo[] memberInfos, MultiMap<PsiElement, LocalizeValue> conflicts) {
        myClass = aClass;

        myMovedMembers = new HashSet<>();
        myAbstractMembers = new HashSet<>();
        for (MemberInfo memberInfo : memberInfos) {
            PsiMember member = memberInfo.getMember();
            if (memberInfo.isChecked() && (!(memberInfo.getMember() instanceof PsiClass) || memberInfo.getOverrides() == null)) {
                myMovedMembers.add(member);
                if (memberInfo.isToAbstract()) {
                    myAbstractMembers.add((PsiMethod) member);
                }
            }
        }

        myConflicts = conflicts;
    }

    public MultiMap<PsiElement, LocalizeValue> getConflicts() {
        return myConflicts;
    }

    public Set<PsiMember> getMovedMembers() {
        return myMovedMembers;
    }

    public Set<PsiMethod> getAbstractMembers() {
        return myAbstractMembers;
    }

    @RequiredReadAction
    public void checkSourceClassConflicts() {
        PsiElement[] children = myClass.getChildren();
        for (PsiElement child : children) {
            if (child instanceof PsiMember && !myMovedMembers.contains(child)) {
                child.accept(new UsedMovedMembersConflictsCollector(child));
            }
        }

        PsiAnnotation annotation = AnnotationUtil.findAnnotation(myClass, CommonClassNames.JAVA_LANG_FUNCTIONAL_INTERFACE);
        if (annotation != null && myMovedMembers.contains(LambdaUtil.getFunctionalInterfaceMethod(myClass))) {
            myConflicts.putValue(annotation, JavaRefactoringLocalize.functionalInterfaceBroken());
        }
        boolean isAbstract = myClass.hasModifierProperty(PsiModifier.ABSTRACT);
        for (PsiMember member : myMovedMembers) {
            if (!member.hasModifierProperty(PsiModifier.STATIC)) {
                member.accept(new JavaRecursiveElementWalkingVisitor() {
                    @Override
                    public void visitMethodCallExpression(PsiMethodCallExpression expression) {
                        super.visitMethodCallExpression(expression);
                        if (expression.getMethodExpression().getQualifierExpression() instanceof PsiSuperExpression) {
                            PsiMethod resolvedMethod = expression.resolveMethod();
                            if (resolvedMethod != null) {
                                PsiClass resolvedClass = resolvedMethod.getContainingClass();
                                if (resolvedClass != null && myClass.isInheritor(resolvedClass, true)) {
                                    PsiMethod methodBySignature = myClass.findMethodBySignature(resolvedMethod, false);
                                    if (methodBySignature != null && !myMovedMembers.contains(methodBySignature)) {
                                        myConflicts.putValue(expression, JavaLocalize.pushDownSuperMethodCallChangedConflict());
                                    }
                                }
                            }
                        }
                    }
                });
            }
            if (!member.hasModifierProperty(PsiModifier.STATIC) && member instanceof PsiMethod method && !myAbstractMembers.contains(method)) {
                Set<PsiClass> unrelatedDefaults = new LinkedHashSet<>();
                for (PsiMethod superMethod : method.findSuperMethods()) {
                    if (!isAbstract && superMethod.hasModifierProperty(PsiModifier.ABSTRACT)) {
                        myConflicts.putValue(member, JavaLocalize.pushDownMissedImplementationConflict(
                            RefactoringUIUtil.getDescription(myClass, false),
                            RefactoringUIUtil.getDescription(superMethod, false)
                        ));
                        break;
                    }
                    if (superMethod.hasModifierProperty(PsiModifier.DEFAULT)) {
                        unrelatedDefaults.add(superMethod.getContainingClass());
                        if (unrelatedDefaults.size() > 1) {
                            List<PsiClass> supers = new ArrayList<>(unrelatedDefaults);
                            supers.sort(Comparator.comparing(PsiClass::getName));
                            PsiClass lastClass = supers.removeLast();
                            myConflicts.putValue(member, JavaRefactoringLocalize.pushDownUnrelatedDefaultsConflict(
                                RefactoringUIUtil.getDescription(myClass, false),
                                supers.stream().map(aClass -> RefactoringUIUtil.getDescription(aClass, false).get()).collect(Collectors.joining(", ")),
                                RefactoringUIUtil.getDescription(lastClass, false)
                            ).capitalize());
                            break;
                        }
                    }
                }
            }
        }
    }

    @RequiredReadAction
    public void checkTargetClassConflicts(@Nullable PsiElement targetElement, @Nullable PsiElement context) {
        if (targetElement instanceof PsiFunctionalExpression) {
            myConflicts.putValue(targetElement, JavaRefactoringLocalize.functionalInterfaceBroken());
            return;
        }

        PsiClass targetClass = targetElement instanceof PsiClass psiClass ? psiClass : null;
        if (targetClass != null) {
            for (PsiMember movedMember : myMovedMembers) {
                checkMemberPlacementInTargetClassConflict(targetClass, movedMember);
            }
        }
        Members:
        for (PsiMember member : myMovedMembers) {
            if (member.hasModifierProperty(PsiModifier.STATIC)) {
                continue;
            }
            for (PsiReference ref : ReferencesSearch.search(member, member.getResolveScope(), false).findAll()) {
                PsiElement element = ref.getElement();
                if (element instanceof PsiReferenceExpression referenceExpression) {
                    if (myConflicts.containsKey(element)) {
                        continue;
                    }
                    PsiExpression qualifier = referenceExpression.getQualifierExpression();
                    if (qualifier instanceof PsiSuperExpression && isSuperCallToBeInlined(member, targetClass, myClass)) {
                        continue;
                    }
                    if (qualifier != null) {
                        PsiClass aClass = null;
                        if (qualifier.getType() instanceof PsiClassType classType) {
                            aClass = classType.resolve();
                        }
                        else if (qualifier instanceof PsiReferenceExpression qualifierRef && qualifierRef.resolve() instanceof PsiClass psiClass) {
                            aClass = psiClass;
                        }

                        if (!InheritanceUtil.isInheritorOrSelf(aClass, targetClass, true)) {
                            myConflicts.putValue(referenceExpression, RefactoringLocalize.pushedMembersWillNotBeVisibleFromCertainCallSites());
                            break Members;
                        }
                    }
                }
            }
        }
        if (context != null) {
            RefactoringConflictsUtil.analyzeAccessibilityConflicts(myMovedMembers, targetClass, myConflicts, null, context, myAbstractMembers);
        }
    }

    @RequiredReadAction
    public void checkMemberPlacementInTargetClassConflict(PsiClass targetClass, PsiMember movedMember) {
        if (movedMember instanceof PsiField movedField) {
            String name = movedField.getName();
            PsiField field = targetClass.findFieldByName(name, false);
            if (field != null) {
                LocalizeValue message = RefactoringLocalize.zeroAlreadyContainsField1(
                    RefactoringUIUtil.getDescription(targetClass, false),
                    CommonRefactoringUtil.htmlEmphasize(name)
                );
                myConflicts.putValue(field, message.capitalize());
            }
        }
        else if (movedMember instanceof PsiMethod method) {
            PsiModifierList modifierList = movedMember.getModifierList();
            assert modifierList != null;
            if (!modifierList.hasModifierProperty(PsiModifier.ABSTRACT)) {
                PsiMethod overrider = MethodSignatureUtil.findMethodBySuperMethod(targetClass, method, false);
                if (overrider != null && ReferencesSearch.search(method, new LocalSearchScope(overrider)).findAll().size() != 1) {
                    LocalizeValue message = RefactoringLocalize.zeroIsAlreadyOverriddenIn1(
                        RefactoringUIUtil.getDescription(method, true),
                        RefactoringUIUtil.getDescription(targetClass, false)
                    );
                    myConflicts.putValue(overrider, message.capitalize());
                }
            }
        }
        else if (movedMember instanceof PsiClass aClass) {
            String name = aClass.getName();
            PsiClass[] allInnerClasses = targetClass.getAllInnerClasses();
            for (PsiClass innerClass : allInnerClasses) {
                if (innerClass.equals(movedMember)) {
                    continue;
                }

                if (Objects.requireNonNull(name).equals(innerClass.getName())) {
                    LocalizeValue message = RefactoringLocalize.zeroAlreadyContainsInnerClassNamed1(
                        RefactoringUIUtil.getDescription(targetClass, false),
                        CommonRefactoringUtil.htmlEmphasize(name)
                    );
                    myConflicts.putValue(innerClass, message);
                }
            }
        }

        if (movedMember.hasModifierProperty(PsiModifier.STATIC)
            && !targetClass.hasModifierProperty(PsiModifier.STATIC)
            && !(targetClass.getParent() instanceof PsiFile)
            && !PsiUtil.isAvailable(JavaFeature.INNER_STATICS, targetClass)) {
            myConflicts.putValue(movedMember, JavaLocalize.pushDownStaticNonstaticConflict(
                RefactoringUIUtil.getDescription(movedMember, false),
                RefactoringUIUtil.getDescription(targetClass, false)
            ));
        }
    }

    @RequiredReadAction
    public static boolean isSuperCallToBeInlined(PsiMember member, @Nullable PsiClass targetClass, PsiClass sourceClass) {
        if (member instanceof PsiMethod method && targetClass != null) {
            PsiSubstitutor substitutor = TypeConversionUtil.getSuperClassSubstitutor(sourceClass, targetClass, PsiSubstitutor.EMPTY);
            PsiMethod methodInTarget = MethodSignatureUtil.findMethodBySuperSignature(targetClass, method.getSignature(substitutor), true);
            return methodInTarget != null && targetClass.equals(methodInTarget.getContainingClass());
        }
        return false;
    }

    private class UsedMovedMembersConflictsCollector extends ClassMemberReferencesVisitor {
        private final PsiElement mySource;

        UsedMovedMembersConflictsCollector(PsiElement source) {
            super(myClass);
            mySource = source;
        }

        @Override
        @RequiredReadAction
        protected void visitClassMemberReferenceElement(PsiMember classMember, PsiJavaCodeReferenceElement classMemberReference) {
            if (myMovedMembers.contains(classMember) && !myAbstractMembers.contains(classMember)) {
                LocalizeValue message = RefactoringLocalize.zeroUses1WhichIsPushedDown(
                    RefactoringUIUtil.getDescription(mySource, false),
                    RefactoringUIUtil.getDescription(classMember, false)
                );
                myConflicts.putValue(mySource, message.capitalize());
            }
        }
    }
}
