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

/*
 * User: anna
 * Date: 02-Feb-2009
 */
package com.intellij.java.impl.refactoring.replaceConstructorWithBuilder.usageInfo;

import com.intellij.java.language.psi.*;
import consulo.util.lang.Comparing;
import consulo.util.lang.StringUtil;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.codeStyle.VariableKind;
import com.intellij.java.impl.refactoring.replaceConstructorWithBuilder.ParameterData;
import consulo.language.editor.refactoring.util.FixableUsageInfo;
import consulo.language.util.IncorrectOperationException;

import java.util.Map;

public class ReplaceConstructorWithSettersChainInfo extends FixableUsageInfo {
  private final String  myBuilderClass;
  private final Map<String, ParameterData> myParametersMap;

  public ReplaceConstructorWithSettersChainInfo(PsiNewExpression constructorReference, String builderClass, Map<String, ParameterData> parametersMap) {
    super(constructorReference);
    myBuilderClass = builderClass;
    myParametersMap = parametersMap;
  }

  public void fixUsage() throws IncorrectOperationException {
    PsiNewExpression expr = (PsiNewExpression)getElement();
    if (expr != null) {
      PsiElementFactory elementFactory = JavaPsiFacade.getInstance(expr.getProject()).getElementFactory();
      PsiMethod constructor = expr.resolveConstructor();
      if (constructor != null) {
        StringBuffer buf = new StringBuffer();
        PsiExpressionList argumentList = expr.getArgumentList();
        if (argumentList != null) {
          PsiExpression[] args = argumentList.getExpressions();
          PsiParameter[] parameters = constructor.getParameterList().getParameters();

          JavaCodeStyleManager styleManager = JavaCodeStyleManager.getInstance(constructor.getProject());
          for (int i = 0; i < Math.min(constructor.getParameterList().getParametersCount(), args.length); i++) {
            String arg = args[i].getText();
            if (parameters[i].isVarArgs()) {
              for(int ia = i + 1; ia < args.length; ia++) {
                arg += ", " + args[ia].getText();
              }
            }

            String pureParamName = styleManager.variableNameToPropertyName(parameters[i].getName(), VariableKind.PARAMETER);
            ParameterData data = myParametersMap.get(pureParamName);
            if (!Comparing.strEqual(arg, data.getDefaultValue()) || data.isInsertSetter()) {
              buf.append(data.getSetterName()).append("(").append(arg).append(").");
            }
          }

          PsiExpression settersChain = elementFactory.createExpressionFromText(
            "new " + myBuilderClass + "()." + buf.toString() + "create" + StringUtil.capitalize(constructor.getName()) + "()",
            null);

          styleManager.shortenClassReferences(expr.replace(settersChain));
        }
      }
    }
  }
}