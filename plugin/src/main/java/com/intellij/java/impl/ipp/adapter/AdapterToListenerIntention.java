/*
 * Copyright 2009 Bas Leijdekkers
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
package com.intellij.java.impl.ipp.adapter;

import com.intellij.java.impl.ipp.base.MutablyNamedIntention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.impl.psi.codeStyle.JavaCodeStyle;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.javadoc.PsiDocComment;
import com.intellij.java.language.psi.util.PsiUtil;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;

import java.util.ArrayList;
import java.util.List;

@ExtensionImpl
public class AdapterToListenerIntention extends MutablyNamedIntention {
    @Override
    public String getId() {
        return "java.AdapterToListenerIntention";
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{JavaIntentionLocalize.groupDeclaration()};
    }

    @Override
    public LocalizeValue getDescription() {
        return JavaIntentionLocalize.adapterToListenerDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            JavaFileType.INSTANCE,
            JavaIntentionLocalize.adapterToListenerBefore(),
            JavaIntentionLocalize.adapterToListenerAfter()
        ));
    }

    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new AdapterToListenerPredicate();
    }

    @Override
    protected LocalizeValue getTextForElement(PsiElement element) {
        String text = element.getText();
        return IntentionPowerPackLocalize.adapterToListenerIntentionName(text);
    }

    @Override
    public LocalizeValue getName() {
        return IntentionPowerPackLocalize.adapterToListenerIntentionFamilyName();
    }

    @Override
    protected void processIntention(PsiElement element)
        throws IncorrectOperationException {
        PsiElement parent = element.getParent();
        PsiElement grandParent = parent.getParent();
        if (!(grandParent instanceof PsiClass)) {
            return;
        }
        PsiClass aClass = (PsiClass) grandParent;
        PsiReferenceList extendsList = aClass.getExtendsList();
        if (extendsList == null) {
            return;
        }
        PsiJavaCodeReferenceElement[] extendsReferences =
            extendsList.getReferenceElements();
        if (extendsReferences.length != 1) {
            return;
        }
        PsiJavaCodeReferenceElement extendsReference =
            extendsReferences[0];
        PsiElement target = extendsReference.resolve();
        if (!(target instanceof PsiClass)) {
            return;
        }
        PsiClass extendsClass = (PsiClass) target;
        PsiReferenceList implementsList =
            extendsClass.getImplementsList();
        if (implementsList == null) {
            return;
        }
        PsiJavaCodeReferenceElement[] implementsReferences =
            implementsList.getReferenceElements();
        List<PsiJavaCodeReferenceElement> listenerReferences =
            new ArrayList();
        for (PsiJavaCodeReferenceElement implementsReference :
            implementsReferences) {
            String name = implementsReference.getReferenceName();
            if (name != null && !name.endsWith("Listener")) {
                continue;
            }
            PsiElement implementsTarget = implementsReference.resolve();
            if (!(implementsTarget instanceof PsiClass)) {
                continue;
            }
            PsiClass implementsClass = (PsiClass) implementsTarget;
            if (!implementsClass.isInterface()) {
                continue;
            }
            PsiMethod[] methods = implementsClass.getMethods();
            for (PsiMethod method : methods) {
                PsiMethod overridingMethod =
                    aClass.findMethodBySignature(method, false);
                if (overridingMethod == null) {
                    implementMethodInClass(method, aClass);
                    continue;
                }
                PsiMethod[] superMethods =
                    overridingMethod.findSuperMethods(implementsClass);
                for (PsiMethod superMethod : superMethods) {
                    if (!superMethod.equals(method)) {
                        continue;
                    }
                    removeCallsToSuperMethodFromMethod(overridingMethod,
                        extendsClass);
                }
            }
            listenerReferences.add(implementsReference);
        }
        extendsReference.delete();
        PsiReferenceList referenceList = aClass.getImplementsList();
        if (referenceList != null) {
            for (PsiJavaCodeReferenceElement listenerReference :
                listenerReferences) {
                referenceList.add(listenerReference);
            }
        }
    }

    private static void removeCallsToSuperMethodFromMethod(
        PsiMethod overridingMethod,
        PsiClass superClass) {
        PsiCodeBlock body = overridingMethod.getBody();
        if (body == null) {
            return;
        }
        PsiStatement[] statements = body.getStatements();
        for (PsiStatement statement : statements) {
            if (!(statement instanceof PsiExpressionStatement)) {
                continue;
            }
            PsiExpressionStatement expressionStatement =
                (PsiExpressionStatement) statement;
            PsiExpression expression =
                expressionStatement.getExpression();
            if (!(expression instanceof PsiMethodCallExpression)) {
                continue;
            }
            PsiMethodCallExpression
                methodCallExpression =
                (PsiMethodCallExpression) expression;
            PsiReferenceExpression methodExpression =
                methodCallExpression.getMethodExpression();
            PsiExpression qualifier =
                methodExpression.getQualifierExpression();
            if (!(qualifier instanceof PsiSuperExpression)) {
                continue;
            }
            PsiMethod targetMethod =
                methodCallExpression.resolveMethod();
            if (targetMethod == null) {
                continue;
            }
            PsiClass containingClass = targetMethod.getContainingClass();
            if (!superClass.equals(containingClass)) {
                continue;
            }
            statement.delete();
        }
    }

    private static void implementMethodInClass(PsiMethod method,
                                               PsiClass aClass) {
        PsiMethod newMethod = (PsiMethod) aClass.add(method);
        PsiDocComment comment = newMethod.getDocComment();
        if (comment != null) {
            comment.delete();
        }
        PsiModifierList modifierList = newMethod.getModifierList();
        modifierList.setModifierProperty(PsiModifier.ABSTRACT, false);
        Project project = aClass.getProject();
        CodeStyleValues codeStyleSettings =
            JavaCodeStyle.of(aClass);
        if (codeStyleSettings.get(JavaCodeStyle.INSERT_OVERRIDE_ANNOTATION) &&
            PsiUtil.isLanguageLevel6OrHigher(aClass)) {
            modifierList.addAnnotation(CommonClassNames.JAVA_LANG_OVERRIDE);
        }
        PsiElementFactory factory =
            JavaPsiFacade.getElementFactory(project);
        PsiCodeBlock codeBlock = factory.createCodeBlock();
        newMethod.add(codeBlock);
    }
}