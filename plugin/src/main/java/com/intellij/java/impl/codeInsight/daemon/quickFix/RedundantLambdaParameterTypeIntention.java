/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package com.intellij.java.impl.codeInsight.daemon.quickFix;

import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.impl.source.resolve.DefaultParameterTypeInferencePolicy;
import com.intellij.java.language.psi.infos.MethodCandidateInfo;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.analysis.impl.localize.JavaIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.ElementIntentionTool;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.List;


/**
 * User: anna
 */
@ExtensionImpl
public class RedundantLambdaParameterTypeIntention extends ElementIntentionTool {
  public static final Logger LOG = Logger.getInstance(RedundantLambdaParameterTypeIntention.class);

  @Override
  public String getId() {
    return "java.RedundantLambdaParameterTypeIntention";
  }

  @Override
  public Language getLanguage() {
    return JavaLanguage.INSTANCE;
  }

  @Override
  public LocalizeValue[] getGroupPath() {
    return new LocalizeValue[]{JavaIntentionLocalize.groupDeclaration()};
  }

  @Override
  public LocalizeValue getDescription() {
    return JavaIntentionLocalize.redundantLambdaParameterTypeDescription();
  }

  @Override
  public List<IntentionExample> getExamples() {
    return List.of(new IntentionExample(
      JavaFileType.INSTANCE,
      JavaIntentionLocalize.redundantLambdaParameterTypeBefore(),
      JavaIntentionLocalize.redundantLambdaParameterTypeAfter()
    ));
  }

  @Override
  public LocalizeValue getName() {
    return LocalizeValue.localizeTODO("Remove redundant types");
  }

  @Override
  @RequiredReadAction
  protected @Nullable LocalizeValue getFixName(IntentionContext context, PsiElement element) {
    Project project = context.project();
    PsiParameterList parameterList = PsiTreeUtil.getParentOfType(element, PsiParameterList.class);
    if (parameterList == null) {
      return null;
    }
    PsiElement parent = parameterList.getParent();
    if (!(parent instanceof PsiLambdaExpression)) {
      return null;
    }
    PsiLambdaExpression expression = (PsiLambdaExpression) parent;
    PsiParameter[] parameters = parameterList.getParameters();
    for (PsiParameter parameter : parameters) {
      if (parameter.getTypeElement() == null) {
        return null;
      }
    }
    if (parameters.length == 0) {
      return null;
    }
    PsiType functionalInterfaceType = LambdaUtil.getFunctionalInterfaceType(expression, true);
    if (functionalInterfaceType != null) {
      PsiElement lambdaParent = expression.getParent();
      if (lambdaParent instanceof PsiExpressionList) {
        PsiElement gParent = lambdaParent.getParent();
        if (gParent instanceof PsiCallExpression && ((PsiCallExpression) gParent).getTypeArguments().length
            == 0) {
          JavaResolveResult resolveResult = ((PsiCallExpression) gParent).resolveMethodGenerics();
          PsiMethod method = (PsiMethod) resolveResult.getElement();
          if (method == null) {
            return null;
          }
          int idx = LambdaUtil.getLambdaIdx((PsiExpressionList) lambdaParent, expression);
          if (idx < 0) {
            return null;
          }

          PsiTypeParameter[] typeParameters = method.getTypeParameters();
          PsiExpression[] arguments = ((PsiExpressionList) lambdaParent).getExpressions();
          JavaPsiFacade javaPsiFacade = JavaPsiFacade.getInstance(project);
          arguments[idx] = javaPsiFacade.getElementFactory().createExpressionFromText("(" + StringUtil.join
              (expression.getParameterList().getParameters(), parameter -> parameter.getName(), ", ") + ") -> {}", expression);
          PsiParameter[] methodParams = method.getParameterList().getParameters();
          PsiSubstitutor substitutor = javaPsiFacade.getResolveHelper().inferTypeArguments
              (typeParameters, methodParams, arguments, ((MethodCandidateInfo) resolveResult)
                  .getSiteSubstitutor(), gParent, DefaultParameterTypeInferencePolicy.INSTANCE);

          for (PsiTypeParameter parameter : typeParameters) {
            PsiType psiType = substitutor.substitute(parameter);
            if (psiType == null || dependsOnTypeParams(psiType, expression, parameter)) {
              return null;
            }
          }


          PsiType paramType;
          if (idx < methodParams.length) {
            paramType = methodParams[idx].getType();
          } else {
            PsiParameter lastParam = methodParams[methodParams.length - 1];
            if (!lastParam.isVarArgs()) {
              return null;
            }
            paramType = ((PsiEllipsisType) lastParam.getType()).getComponentType();
          }
          return functionalInterfaceType.isAssignableFrom(substitutor.substitute(paramType)) ? getName() : null;
        }
      }
      if (!LambdaUtil.isLambdaFullyInferred(expression, functionalInterfaceType)) {
        return null;
      }
      return getName();
    }
    return null;
  }

  @Override
  protected void applyFix(IntentionContext context, PsiElement element) {
    PsiLambdaExpression lambdaExpression = PsiTreeUtil.getParentOfType(element, PsiLambdaExpression.class);
    removeTypes(lambdaExpression);
  }

  private static void removeTypes(PsiLambdaExpression lambdaExpression) {
    if (lambdaExpression != null) {
      PsiParameter[] parameters = lambdaExpression.getParameterList().getParameters();
      String text;
      if (parameters.length == 1) {
        text = parameters[0].getName();
      } else {
        text = "(" + StringUtil.join(parameters, parameter -> parameter.getName(), ", ") + ")";
      }
      PsiLambdaExpression expression = (PsiLambdaExpression) JavaPsiFacade.getElementFactory
          (lambdaExpression.getProject()).createExpressionFromText(text + "->{}", lambdaExpression);
      lambdaExpression.getParameterList().replace(expression.getParameterList());
    }
  }

  private static boolean dependsOnTypeParams(PsiType type, PsiLambdaExpression expr, PsiTypeParameter param2Check) {
    return LambdaUtil.depends(type, new LambdaUtil.TypeParamsChecker(expr, PsiUtil.resolveGenericsClassInType
        (LambdaUtil.getFunctionalInterfaceType(expr, false)).getElement()), param2Check);
  }
}
