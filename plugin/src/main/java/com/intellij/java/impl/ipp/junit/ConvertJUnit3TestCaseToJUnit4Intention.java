/*
 * Copyright 2009-2012 Bas Leijdekkers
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
package com.intellij.java.impl.ipp.junit;

import com.intellij.java.impl.ipp.base.Intention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;

import java.util.List;

@ExtensionImpl
public class ConvertJUnit3TestCaseToJUnit4Intention extends Intention {
    @Override
    public String getId() {
        return "java.ConvertJUnit3TestCaseToJUnit4Intention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupJunit()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.convertJUnit3TestCaseToJUnit4Description();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.convertJUnit3TestCaseToJUnit4Before(),
            JavaIntentionLocalize.convertJUnit3TestCaseToJUnit4After()
        ));
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.convertJUnit3TestCaseToJUnit4IntentionName();
    }

    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new ConvertJUnit3TestCaseToJUnit4Predicate();
    }

    @Override
    protected void processIntention(PsiElement element) throws IncorrectOperationException {
        PsiElement parent = element.getParent();
        if (!(parent instanceof PsiClass)) {
            return;
        }
        PsiClass aClass = (PsiClass) parent;
        PsiReferenceList extendsList = aClass.getExtendsList();
        if (extendsList == null) {
            return;
        }
        PsiMethod[] methods = aClass.getMethods();
        for (PsiMethod method : methods) {
            String name = method.getName();
            if (method.hasModifierProperty(PsiModifier.STATIC)) {
                continue;
            }
            PsiType returnType = method.getReturnType();
            if (!PsiType.VOID.equals(returnType)) {
                continue;
            }
            PsiModifierList modifierList = method.getModifierList();
            if (name.startsWith("test")) {
                addAnnotationIfNotPresent(modifierList, "org.junit.Test");
            }
            else if (name.equals("setUp")) {
                transformSetUpOrTearDownMethod(method);
                addAnnotationIfNotPresent(modifierList, "org.junit.Before");
            }
            else if (name.equals("tearDown")) {
                transformSetUpOrTearDownMethod(method);
                addAnnotationIfNotPresent(modifierList, "org.junit.After");
            }
            method.accept(new MethodCallModifier());
        }
        PsiJavaCodeReferenceElement[] referenceElements = extendsList.getReferenceElements();
        for (PsiJavaCodeReferenceElement referenceElement : referenceElements) {
            referenceElement.delete();
        }
    }

    private static void addAnnotationIfNotPresent(PsiModifierList modifierList, String qualifiedAnnotationName) {
        if (modifierList.findAnnotation(qualifiedAnnotationName) != null) {
            return;
        }
        PsiAnnotation annotation = modifierList.addAnnotation(qualifiedAnnotationName);
        Project project = modifierList.getProject();
        JavaCodeStyleManager codeStyleManager = JavaCodeStyleManager.getInstance(project);
        codeStyleManager.shortenClassReferences(annotation);
    }

    private static void transformSetUpOrTearDownMethod(PsiMethod method) {
        PsiModifierList modifierList = method.getModifierList();
        if (modifierList.hasModifierProperty(PsiModifier.PROTECTED)) {
            modifierList.setModifierProperty(PsiModifier.PROTECTED, false);
        }
        if (!modifierList.hasModifierProperty(PsiModifier.PUBLIC)) {
            modifierList.setModifierProperty(PsiModifier.PUBLIC, true);
        }
        PsiAnnotation overrideAnnotation = modifierList.findAnnotation(CommonClassNames.JAVA_LANG_OVERRIDE);
        if (overrideAnnotation != null) {
            overrideAnnotation.delete();
        }
        method.accept(new SuperLifeCycleCallRemover(method.getName()));
    }

    private static class SuperLifeCycleCallRemover extends JavaRecursiveElementVisitor {

        private final String myLifeCycleMethodName;

        private SuperLifeCycleCallRemover(String lifeCycleMethodName) {
            myLifeCycleMethodName = lifeCycleMethodName;
        }

        @Override
        public void visitMethodCallExpression(PsiMethodCallExpression expression) {
            super.visitMethodCallExpression(expression);
            PsiReferenceExpression methodExpression = expression.getMethodExpression();
            String methodName = methodExpression.getReferenceName();
            if (!myLifeCycleMethodName.equals(methodName)) {
                return;
            }
            PsiExpression target = methodExpression.getQualifierExpression();
            if (!(target instanceof PsiSuperExpression)) {
                return;
            }
            expression.delete();
        }
    }

    private static class MethodCallModifier extends JavaRecursiveElementVisitor {

        @Override
        public void visitMethodCallExpression(PsiMethodCallExpression expression) {
            super.visitMethodCallExpression(expression);
            PsiReferenceExpression methodExpression = expression.getMethodExpression();
            if (methodExpression.getQualifierExpression() != null) {
                return;
            }
            PsiMethod method = expression.resolveMethod();
            if (method == null) {
                return;
            }
            PsiClass aClass = method.getContainingClass();
            if (aClass == null) {
                return;
            }
            String name = aClass.getQualifiedName();
            if (!"junit.framework.Assert".equals(name)) {
                return;
            }
            String newExpressionText = "org.junit.Assert." + expression.getText();
            Project project = expression.getProject();
            PsiElementFactory factory = JavaPsiFacade.getElementFactory(project);
            PsiExpression newExpression = factory.createExpressionFromText(newExpressionText, expression);
            JavaCodeStyleManager codeStyleManager = JavaCodeStyleManager.getInstance(project);
            PsiElement replacedExpression = expression.replace(newExpression);
            codeStyleManager.shortenClassReferences(replacedExpression);
        }
    }
}
