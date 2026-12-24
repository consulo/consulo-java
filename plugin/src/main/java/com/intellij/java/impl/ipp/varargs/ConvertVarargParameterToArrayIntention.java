/*
 * Copyright 2006-2011 Bas Leijdekkers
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
package com.intellij.java.impl.ipp.varargs;

import com.intellij.java.impl.ipp.base.Intention;
import com.intellij.java.impl.ipp.base.PsiElementPredicate;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.siyeh.localize.IntentionPowerPackLocalize;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.util.query.Query;
import consulo.codeEditor.Editor;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.editor.intention.IntentionMetaData;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiReference;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;

@ExtensionImpl
@IntentionMetaData(ignoreId = "java.ConvertVarargParameterToArrayIntention", fileExtensions = "java", categories = {"Java", "Declaration"})
public class ConvertVarargParameterToArrayIntention extends Intention {
    @Override
    public LocalizeValue getText() {
        return IntentionPowerPackLocalize.convertVarargParameterToArrayIntentionName();
    }

    protected PsiElementPredicate getElementPredicate() {
        return new ConvertVarargParameterToArrayPredicate();
    }

    @Override
    @RequiredReadAction
    public IntentionPreviewInfo generatePreview(Project project, Editor editor, PsiFile psiFile) {
        return IntentionPreviewInfo.EMPTY;
    }

    protected void processIntention(PsiElement element)
        throws IncorrectOperationException {
        PsiParameterList parameterList = (PsiParameterList) element;
        convertVarargsToArray(parameterList);
    }

    private static void convertVarargsToArray(PsiParameterList parameterList)
        throws IncorrectOperationException {
        PsiParameter[] parameters = parameterList.getParameters();
        if (parameters.length == 0) {
            return;
        }
        PsiParameter lastParameter = parameters[parameters.length - 1];
        if (lastParameter == null || !lastParameter.isVarArgs()) {
            return;
        }
        PsiEllipsisType type =
            (PsiEllipsisType) lastParameter.getType();
        PsiMethod method = (PsiMethod) parameterList.getParent();
        Query<PsiReference> query = ReferencesSearch.search(method);
        PsiType componentType = type.getComponentType();
        String typeText = componentType.getCanonicalText();
        int parameterIndex =
            parameterList.getParameterIndex(lastParameter);
        for (PsiReference reference : query) {
            PsiElement referenceElement = reference.getElement();
            if (!(referenceElement instanceof PsiReferenceExpression)) {
                continue;
            }
            PsiReferenceExpression referenceExpression =
                (PsiReferenceExpression) referenceElement;
            PsiMethodCallExpression methodCallExpression =
                (PsiMethodCallExpression) referenceExpression.getParent();
            modifyCall(methodCallExpression, typeText, parameterIndex);
        }
        PsiType arrayType = type.toArrayType();
        Project project = lastParameter.getProject();
        PsiElementFactory factory =
            JavaPsiFacade.getElementFactory(project);
        PsiTypeElement newTypeElement =
            factory.createTypeElement(arrayType);
        PsiTypeElement typeElement =
            lastParameter.getTypeElement();
        typeElement.replace(newTypeElement);
    }

    public static void modifyCall(PsiMethodCallExpression methodCallExpression,
                                  String arrayTypeText,
                                  int indexOfFirstVarargArgument)
        throws IncorrectOperationException {
        PsiExpressionList argumentList =
            methodCallExpression.getArgumentList();
        PsiExpression[] arguments = argumentList.getExpressions();
        StringBuilder builder = new StringBuilder("new ");
        builder.append(arrayTypeText);
        builder.append("[]{");
        if (arguments.length > indexOfFirstVarargArgument) {
            PsiExpression firstArgument =
                arguments[indexOfFirstVarargArgument];
            String firstArgumentText = firstArgument.getText();
            builder.append(firstArgumentText);
            for (int i = indexOfFirstVarargArgument + 1;
                 i < arguments.length; i++) {
                builder.append(',');
                builder.append(arguments[i].getText());
            }
        }
        builder.append('}');
        Project project = methodCallExpression.getProject();
        PsiElementFactory factory =
            JavaPsiFacade.getElementFactory(project);
        PsiExpression arrayExpression =
            factory.createExpressionFromText(builder.toString(),
                methodCallExpression);
        if (arguments.length > indexOfFirstVarargArgument) {
            PsiExpression firstArgument =
                arguments[indexOfFirstVarargArgument];
            argumentList.deleteChildRange(firstArgument,
                arguments[arguments.length - 1]);
            argumentList.add(arrayExpression);
        }
        else {
            argumentList.add(arrayExpression);
        }
        JavaCodeStyleManager javaCodeStyleManager =
            JavaCodeStyleManager.getInstance(project);
        javaCodeStyleManager.shortenClassReferences(argumentList);
        CodeStyleManager codeStyleManager =
            CodeStyleManager.getInstance(project);
        codeStyleManager.reformat(argumentList);
    }
}