/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package com.intellij.java.analysis.impl.codeInsight.daemon.impl.quickfix;

import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.util.InheritanceUtil;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

/**
 * @author Dmitry Batkovich
 */
public class WrapArrayToArraysAsListFix extends MethodArgumentFix {
  public static final ArgumentFixerActionFactory REGISTAR = new MyFixerActionFactory();

  protected WrapArrayToArraysAsListFix( PsiExpressionList list,
                                       int i,
                                       PsiType toType,
                                       ArgumentFixerActionFactory fixerActionFactory) {
    super(list, i, toType, fixerActionFactory);
  }

  @Override
  public LocalizeValue getText() {
    if (myArgList.getExpressions().length == 1) {
      return JavaQuickFixLocalize.wrapArrayToArraysAsListSingleParameterText();
    } else {
      return JavaQuickFixLocalize.wrapArrayToArraysAsListParameterText(myIndex + 1);
    }
  }

  public static class MyFixerActionFactory extends ArgumentFixerActionFactory {

    @Nullable
    @Override
    protected PsiExpression getModifiedArgument( PsiExpression expression,
                                                PsiType toType) throws IncorrectOperationException {
      PsiType exprType = expression.getType();
      if (!(exprType instanceof PsiArrayType && toType instanceof PsiClassType)) {
        return null;
      }
      PsiClass resolvedToType = ((PsiClassType) toType).resolve();
      if (resolvedToType == null) {
        return null;
      }
      PsiClass javaUtilList = getJavaUtilList(expression);
      if (javaUtilList == null || !InheritanceUtil.isInheritorOrSelf(javaUtilList, resolvedToType, true)) {
        return null;
      }
      PsiType[] parameters = ((PsiClassType) toType).getParameters();
      PsiType arrayComponentType = ((PsiArrayType) exprType).getComponentType();
      if (!(parameters.length == 1 && parameters[0].equals(arrayComponentType))) {
        return null;
      }

      String rawNewExpression = String.format("java.util.Arrays.asList(%s)", expression.getText());
      Project project = expression.getProject();
      PsiExpression newExpression = JavaPsiFacade.getInstance(project).getElementFactory()
          .createExpressionFromText(rawNewExpression, null);
      return (PsiExpression) JavaCodeStyleManager.getInstance(project).shortenClassReferences(newExpression);
    }

    @Nullable
    private static PsiClass getJavaUtilList( PsiElement context) {
      return JavaPsiFacade.getInstance(context.getProject()).findClass(CommonClassNames.JAVA_UTIL_LIST, context.getResolveScope());
    }

    @Override
    public boolean areTypesConvertible( PsiType exprType,
                                       PsiType parameterType,
                                       PsiElement context) {
      return true;
    }

    @Override
    public MethodArgumentFix createFix( PsiExpressionList list, int i, PsiType toType) {
      return new WrapArrayToArraysAsListFix(list, i, toType, this);
    }
  }
}
