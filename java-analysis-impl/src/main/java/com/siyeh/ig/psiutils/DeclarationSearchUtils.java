/*
 * Copyright 2003-2016 Dave Griffith, Bas Leijdekkers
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
package com.siyeh.ig.psiutils;

import com.intellij.java.analysis.codeInspection.ParenthesesUtils;
import com.intellij.java.analysis.impl.psi.controlFlow.DefUseUtil;
import com.intellij.java.language.psi.*;
import consulo.application.progress.ProgressManager;
import consulo.content.scope.SearchScope;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiNamedElement;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.search.PsiSearchHelper;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.project.Project;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class DeclarationSearchUtils {

  private DeclarationSearchUtils() {
  }

  public static boolean variableNameResolvesToTarget(String variableName, PsiVariable target, PsiElement context) {

    Project project = context.getProject();
    JavaPsiFacade psiFacade = JavaPsiFacade.getInstance(project);
    PsiResolveHelper resolveHelper = psiFacade.getResolveHelper();
    PsiVariable variable = resolveHelper.resolveAccessibleReferencedVariable(variableName, context);
    return target.equals(variable);
  }

  public static boolean containsConflictingDeclarations(PsiCodeBlock block, PsiCodeBlock parentBlock) {
    PsiStatement[] statements = block.getStatements();
    if (statements.length == 0) {
      return false;
    }
    List<PsiCodeBlock> followingBlocks = new ArrayList<>();
    collectFollowingBlocks(block.getParent().getNextSibling(), followingBlocks);
    Project project = block.getProject();
    JavaPsiFacade facade = JavaPsiFacade.getInstance(project);
    PsiResolveHelper resolveHelper = facade.getResolveHelper();
    for ( PsiStatement statement : statements) {
      if (!(statement instanceof PsiDeclarationStatement)) {
        continue;
      }
      PsiDeclarationStatement declaration = (PsiDeclarationStatement) statement;
      PsiElement[] variables = declaration.getDeclaredElements();
      for (PsiElement variable : variables) {
        if (!(variable instanceof PsiLocalVariable)) {
          continue;
        }
        PsiLocalVariable localVariable = (PsiLocalVariable) variable;
        String variableName = localVariable.getName();
        if (variableName == null) {
          continue;
        }
        PsiVariable target = resolveHelper.resolveAccessibleReferencedVariable(variableName, parentBlock);
        if (target instanceof PsiLocalVariable) {
          return true;
        }
        for (PsiCodeBlock codeBlock : followingBlocks) {
          PsiVariable target1 = resolveHelper.resolveAccessibleReferencedVariable(variableName, codeBlock);
          if (target1 instanceof PsiLocalVariable) {
            return true;
          }
        }
      }
    }
    return false;
  }

  /**
   * Depth first traversal to find all PsiCodeBlock children.
   */
  private static void collectFollowingBlocks(PsiElement element, List<PsiCodeBlock> out) {
    while (element != null) {
      if (element instanceof PsiCodeBlock) {
        out.add((PsiCodeBlock) element);
      }
      collectFollowingBlocks(element.getFirstChild(), out);
      element = element.getNextSibling();
    }
  }

  public static PsiExpression findDefinition(PsiReferenceExpression referenceExpression, @Nullable PsiVariable variable) {
    if (variable == null) {
      PsiElement target = referenceExpression.resolve();
      if (!(target instanceof PsiVariable)) {
        return null;
      }
      variable = (PsiVariable) target;
    }
    PsiCodeBlock block = PsiTreeUtil.getParentOfType(variable, PsiCodeBlock.class);
    if (block == null) {
      return null;
    }
    PsiElement[] defs = DefUseUtil.getDefs(block, variable, referenceExpression);
    if (defs.length != 1) {
      return null;
    }
    PsiElement def = defs[0];
    if (def instanceof PsiVariable) {
      PsiVariable target = (PsiVariable) def;
      PsiExpression initializer = target.getInitializer();
      return ParenthesesUtils.stripParentheses(initializer);
    } else if (def instanceof PsiReferenceExpression) {
      PsiElement parent = def.getParent();
      if (!(parent instanceof PsiAssignmentExpression)) {
        return null;
      }
      PsiAssignmentExpression assignmentExpression = (PsiAssignmentExpression) parent;
      if (assignmentExpression.getOperationTokenType() != JavaTokenType.EQ) {
        return null;
      }
      return ParenthesesUtils.stripParentheses(assignmentExpression.getRExpression());
    }
    return null;
  }

  public static boolean isTooExpensiveToSearch(PsiNamedElement element, boolean zeroResult) {
    String name = element.getName();
    if (name == null) {
      return true;
    }
    ProgressManager progressManager = ProgressManager.getInstance();
    PsiSearchHelper searchHelper = PsiSearchHelper.SERVICE.getInstance(element.getProject());
    SearchScope useScope = element.getUseScope();
    if (!(useScope instanceof GlobalSearchScope)) {
      return zeroResult;
    }
    PsiSearchHelper.SearchCostResult cost = searchHelper.isCheapEnoughToSearch(name, (GlobalSearchScope) useScope, null, progressManager.getProgressIndicator());
    if (cost == PsiSearchHelper.SearchCostResult.ZERO_OCCURRENCES) {
      return zeroResult;
    }
    return cost == PsiSearchHelper.SearchCostResult.TOO_MANY_OCCURRENCES;
  }
}