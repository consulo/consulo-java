/*
 * Copyright 2000-2013 JetBrains s.r.o.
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
package com.intellij.java.impl.slicer;

import com.intellij.java.indexing.search.searches.MethodReferencesSearch;
import com.intellij.java.indexing.search.searches.OverridingMethodsSearch;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.MethodSignatureUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.progress.ProgressManager;
import consulo.language.psi.PsiCompiledElement;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiReference;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.util.collection.ArrayUtil;
import consulo.util.lang.Pair;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.function.Predicate;

/**
 * @author cdr
 */
public class SliceForwardUtil {
  @RequiredReadAction
  public static boolean processUsagesFlownFromThe(PsiElement element, Predicate<SliceUsage> processor, SliceUsage parent) {
    Pair<PsiElement, PsiSubstitutor> pair = getAssignmentTarget(element, parent);
    if (pair != null) {
      PsiElement target = pair.getFirst();
      PsiSubstitutor substitutor = pair.getSecond();
      if (target instanceof PsiParameter parameter && parameter.getDeclarationScope() instanceof PsiMethod method) {
        int parameterIndex = method.getParameterList().getParameterIndex(parameter);

        Predicate<PsiMethod> myProcessor = override -> {
          if (!parent.getScope().contains(override)) {
            return true;
          }
          PsiSubstitutor superSubstitutor = method == override
            ? substitutor
            : MethodSignatureUtil.getSuperMethodSignatureSubstitutor(method.getSignature(substitutor), override.getSignature(substitutor));

          PsiParameter[] parameters = override.getParameterList().getParameters();
          if (parameters.length <= parameterIndex) {
            return true;
          }
          PsiParameter actualParam = parameters[parameterIndex];

          SliceUsage usage = SliceUtil.createSliceUsage(actualParam, parent, superSubstitutor, parent.indexNesting, "");
          return processor.test(usage);
        };
        if (!myProcessor.test(method)) {
          return false;
        }
        return OverridingMethodsSearch.search(method, parent.getScope().toSearchScope(), true).forEach(myProcessor);
      }

      SliceUsage usage = SliceUtil.createSliceUsage(target, parent, parent.getSubstitutor(), parent.indexNesting, "");
      return processor.test(usage);
    }

    if (element instanceof PsiReferenceExpression ref) {
      if (!(ref.resolve() instanceof PsiVariable variable)) {
        return true;
      }
      return processAssignedFrom(variable, ref, parent, processor);
    }
    if (element instanceof PsiVariable) {
      return processAssignedFrom(element, element, parent, processor);
    }
    if (element instanceof PsiMethod) {
      return processAssignedFrom(element, element, parent, processor);
    }
    return true;
  }

  @RequiredReadAction
  private static boolean processAssignedFrom(PsiElement from,
                                             PsiElement context,
                                             SliceUsage parent,
                                             Predicate<SliceUsage> processor) {
    if (from instanceof PsiLocalVariable) {
      return searchReferencesAndProcessAssignmentTarget(from, context, parent, processor);
    }
    if (from instanceof PsiParameter parameter) {
      Collection<PsiParameter> parametersToAnalyze = new HashSet<>();
      if (parameter.getDeclarationScope() instanceof PsiMethod method) {
        int index = method.getParameterList().getParameterIndex(parameter);

        Collection<PsiMethod> superMethods = new HashSet<>(Arrays.asList(method.findDeepestSuperMethods()));
        superMethods.add(method);
        for (Iterator<PsiMethod> iterator = superMethods.iterator(); iterator.hasNext(); ) {
          ProgressManager.checkCanceled();
          PsiMethod superMethod = iterator.next();
          if (!parent.params.scope.contains(superMethod)) {
            iterator.remove();
          }
        }

        Set<PsiMethod> implementers = new HashSet<>(superMethods);
        for (PsiMethod superMethod : superMethods) {
          ProgressManager.checkCanceled();
          if (!OverridingMethodsSearch.search(superMethod, parent.getScope().toSearchScope(), true).forEach(sub -> {
            ProgressManager.checkCanceled();
            implementers.add(sub);
            return true;
          })) {
            return false;
          }
        }
        for (PsiMethod implementer : implementers) {
          ProgressManager.checkCanceled();
          if (!parent.params.scope.contains(implementer)) {
            continue;
          }
          if (implementer instanceof PsiCompiledElement) {
            implementer = (PsiMethod) implementer.getNavigationElement();
          }

          PsiParameter[] parameters = implementer.getParameterList().getParameters();
          if (index != -1 && index < parameters.length) {
            parametersToAnalyze.add(parameters[index]);
          }
        }
      } else {
        parametersToAnalyze.add(parameter);
      }
      for (PsiParameter psiParameter : parametersToAnalyze) {
        ProgressManager.checkCanceled();

        if (!searchReferencesAndProcessAssignmentTarget(psiParameter, null, parent, processor)) {
          return false;
        }
      }
      return true;
    }
    if (from instanceof PsiField) {
      return searchReferencesAndProcessAssignmentTarget(from, null, parent, processor);
    }

    if (from instanceof PsiMethod method) {
      Collection<PsiMethod> superMethods = new HashSet<>(Arrays.asList(method.findDeepestSuperMethods()));
      superMethods.add(method);
      Set<PsiReference> processed = new HashSet<>(); //usages of super method and overridden method can overlap
      for (PsiMethod containingMethod : superMethods) {
        if (!MethodReferencesSearch.search(containingMethod, parent.getScope().toSearchScope(), true).forEach(reference -> {
          ProgressManager.checkCanceled();
          synchronized (processed) {
            if (!processed.add(reference)) {
              return true;
            }
          }
          PsiElement element = reference.getElement().getParent();

          return processAssignmentTarget(element, parent, processor);
        })) {
          return false;
        }
      }
    }
    return true;
  }

  private static boolean searchReferencesAndProcessAssignmentTarget(PsiElement element,
                                                                    @Nullable PsiElement context,
                                                                    SliceUsage parent,
                                                                    Predicate<SliceUsage> processor) {
    return ReferencesSearch.search(element).forEach(reference -> {
      PsiElement element1 = reference.getElement();
      if (context != null && element1.getTextOffset() < context.getTextOffset()) {
        return true;
      }
      return processAssignmentTarget(element1, parent, processor);
    });
  }

  @RequiredReadAction
  private static boolean processAssignmentTarget(PsiElement element, SliceUsage parent, Predicate<SliceUsage> processor) {
    if (!parent.params.scope.contains(element)) {
      return true;
    }
    if (element instanceof PsiCompiledElement) {
      element = element.getNavigationElement();
    }
    Pair<PsiElement, PsiSubstitutor> pair = getAssignmentTarget(element, parent);
    if (pair != null) {
      SliceUsage usage = SliceUtil.createSliceUsage(element, parent, pair.getSecond(), parent.indexNesting, "");
      return processor.test(usage);
    }
    if (parent.params.showInstanceDereferences && isDereferenced(element)) {
      SliceUsage usage = new SliceDereferenceUsage(element.getParent(), parent, parent.getSubstitutor());
      return processor.test(usage);
    }
    return true;
  }

  private static boolean isDereferenced(PsiElement element) {
    return element instanceof PsiReferenceExpression ref
      && ref.getParent() instanceof PsiReferenceExpression parentRef
      && parentRef.getQualifierExpression() == element;
  }

  private static Pair<PsiElement, PsiSubstitutor> getAssignmentTarget(PsiElement element, SliceUsage parentUsage) {
    element = complexify(element);
    PsiElement target = null;
    PsiSubstitutor substitutor = parentUsage.getSubstitutor();
    //assignment
    PsiElement parent = element.getParent();
    if (parent instanceof PsiAssignmentExpression assignment) {
      if (element.equals(assignment.getRExpression())) {
        PsiElement left = assignment.getLExpression();
        if (left instanceof PsiReferenceExpression) {
          JavaResolveResult result = ((PsiReferenceExpression) left).advancedResolve(false);
          target = result.getElement();
          substitutor = result.getSubstitutor();
        }
      }
    } else if (parent instanceof PsiVariable variable) {
      if (element.equals(variable.getInitializer())) {
        target = variable;
      }
    }
    //method call
    else if (parent instanceof PsiExpressionList exprList && exprList.getParent() instanceof PsiCallExpression methodCall) {
      PsiExpression[] expressions = exprList.getExpressions();
      int index = ArrayUtil.find(expressions, element);
      JavaResolveResult result = methodCall.resolveMethodGenerics();
      PsiMethod method = (PsiMethod) result.getElement();
      if (index != -1 && method != null) {
        PsiParameter[] parameters = method.getParameterList().getParameters();
        if (index < parameters.length) {
          target = parameters[index];
          substitutor = result.getSubstitutor();
        }
      }
    } else if (parent instanceof PsiReturnStatement statement) {
      if (element.equals(statement.getReturnValue())) {
        target = PsiTreeUtil.getParentOfType(statement, PsiMethod.class);
      }
    }

    return target == null ? null : Pair.create(target, substitutor);
  }

  public static PsiElement complexify(PsiElement element) {
    PsiElement parent = element.getParent();
    if (parent instanceof PsiParenthesizedExpression parenthesized && element.equals(parenthesized.getExpression())) {
      return complexify(parent);
    }
    if (parent instanceof PsiTypeCastExpression typeCast && element.equals(typeCast.getOperand())) {
      return complexify(parent);
    }
    return element;
  }
}
