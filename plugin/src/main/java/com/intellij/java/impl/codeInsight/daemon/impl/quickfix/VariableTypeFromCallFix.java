// Copyright 2000-2017 JetBrains s.r.o.
// Use of this source code is governed by the Apache 2.0 license that can be
// found in the LICENSE file.

package com.intellij.java.impl.codeInsight.daemon.impl.quickfix;

import com.intellij.java.analysis.impl.codeInsight.daemon.impl.analysis.HighlightUtil;
import com.intellij.java.impl.refactoring.typeMigration.TypeMigrationProcessor;
import com.intellij.java.impl.refactoring.typeMigration.TypeMigrationRules;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.impl.source.resolve.DefaultParameterTypeInferencePolicy;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.codeEditor.Editor;
import consulo.java.analysis.impl.localize.JavaQuickFixLocalize;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiManager;
import consulo.language.psi.search.PsiSearchHelper;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.usage.UsageViewUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class VariableTypeFromCallFix implements LocalQuickFix {
  private final PsiType myExpressionType;
  private final PsiVariable myVar;

  private VariableTypeFromCallFix(PsiClassType type, PsiVariable var) {
    myExpressionType = type;
    myVar = var;
  }

  @Override
  public LocalizeValue getName() {
    return JavaQuickFixLocalize.fixVariableTypeText(UsageViewUtil.getType(myVar), myVar.getName(), myExpressionType.getCanonicalText());
  }

  @Override
  public boolean isAvailable(ProblemDescriptor descriptor) {
    return myExpressionType.isValid() && myVar.isValid();
  }

  @Override
  public void applyFix(Project project, ProblemDescriptor descriptor) {
    Editor editor = descriptor.getEditor();
    TypeMigrationRules rules = new TypeMigrationRules(project);
    rules.setBoundScope(PsiSearchHelper.SERVICE.getInstance(project).getUseScope(myVar));

    TypeMigrationProcessor.runHighlightingTypeMigration(project, editor, rules, myVar, myExpressionType);
  }

  @Override
  public boolean startInWriteAction() {
    return false;
  }


  public static List<LocalQuickFix> getQuickFixActions(PsiMethodCallExpression methodCall, PsiExpressionList list) {
    JavaResolveResult result = methodCall.getMethodExpression().advancedResolve(false);
    PsiMethod method = (PsiMethod)result.getElement();
    PsiSubstitutor substitutor = result.getSubstitutor();
    PsiExpression[] expressions = list.getExpressions();
    if (method == null) {
      return Collections.emptyList();
    }
    PsiParameter[] parameters = method.getParameterList().getParameters();
    if (parameters.length != expressions.length) {
      return Collections.emptyList();
    }
    List<LocalQuickFix> actions = new ArrayList<>();
    for (int i = 0; i < expressions.length; i++) {
      PsiExpression expression = expressions[i];
      PsiType expressionType = expression.getType();
      if (expressionType instanceof PsiPrimitiveType) {
        expressionType = ((PsiPrimitiveType)expressionType).getBoxedType(expression);
      }
      if (expressionType == null) {
        continue;
      }

      PsiParameter parameter = parameters[i];
      PsiType formalParamType = parameter.getType();
      PsiType parameterType = substitutor.substitute(formalParamType);
      if (parameterType.isAssignableFrom(expressionType)) {
        continue;
      }

      PsiExpression qualifierExpression = methodCall.getMethodExpression().getQualifierExpression();
      if (qualifierExpression instanceof PsiReferenceExpression) {
        PsiElement resolved = ((PsiReferenceExpression)qualifierExpression).resolve();
        if (resolved instanceof PsiVariable) {
          PsiType varType = ((PsiVariable)resolved).getType();
          PsiClass varClass = PsiUtil.resolveClassInType(varType);
          PsiResolveHelper resolveHelper = JavaPsiFacade.getInstance(expression.getProject()).getResolveHelper();
          if (varClass != null) {
            PsiSubstitutor psiSubstitutor =
              resolveHelper.inferTypeArguments(varClass.getTypeParameters(), parameters, expressions, PsiSubstitutor.EMPTY, resolved,
                                               DefaultParameterTypeInferencePolicy.INSTANCE);
            PsiClassType appropriateVarType =
              JavaPsiFacade.getElementFactory(expression.getProject()).createType(varClass, psiSubstitutor);
            if (!varType.equals(appropriateVarType)) {
              actions.add(new VariableTypeFromCallFix(appropriateVarType, (PsiVariable)resolved));
            }
            break;
          }
        }
      }
      actions.addAll(getParameterTypeChangeFixes(method, expression, parameterType));
    }
    return actions;
  }

  private static List<LocalQuickFix> getParameterTypeChangeFixes(PsiMethod method,
                                                                   PsiExpression expression,
                                                                   PsiType parameterType) {
    if (!(expression instanceof PsiReferenceExpression)) {
      return Collections.emptyList();
    }
    List<LocalQuickFix> result = new ArrayList<>();
    PsiManager manager = method.getManager();
    if (manager.isInProject(method)) {
      PsiMethod[] superMethods = method.findDeepestSuperMethods();
      for (PsiMethod superMethod : superMethods) {
        if (!manager.isInProject(superMethod)) {
          return Collections.emptyList();
        }
      }
      PsiElement resolve = ((PsiReferenceExpression)expression).resolve();
      if (resolve instanceof PsiVariable) {
        result.addAll(HighlightUtil.getChangeVariableTypeFixes((PsiVariable)resolve, parameterType));
      }
    }
    return result;
  }
}
