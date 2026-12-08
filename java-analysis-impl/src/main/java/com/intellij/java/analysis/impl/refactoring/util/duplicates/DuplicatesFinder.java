/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package com.intellij.java.analysis.impl.refactoring.util.duplicates;

import consulo.language.editor.PsiEquivalenceUtil;
import com.intellij.java.analysis.impl.refactoring.extractMethod.InputVariables;
import com.intellij.java.language.impl.psi.controlFlow.*;
import com.intellij.java.language.impl.psi.impl.source.PsiImmediateClassType;
import com.intellij.java.language.impl.refactoring.util.RefactoringChangeUtil;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.InheritanceUtil;
import com.intellij.java.language.psi.util.MethodSignatureUtil;
import com.intellij.java.language.psi.util.PsiUtil;
import com.intellij.java.language.psi.util.TypeConversionUtil;
import consulo.language.ast.ASTNode;
import consulo.util.lang.Comparing;
import consulo.util.lang.Pair;
import consulo.language.psi.PsiComment;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiWhiteSpace;
import consulo.language.ast.IElementType;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.psi.PsiUtilCore;
import consulo.util.collection.ArrayUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.logging.Logger;
import consulo.util.collection.primitive.ints.IntList;
import consulo.util.collection.primitive.ints.IntLists;
import consulo.util.dataholder.Key;

import org.jspecify.annotations.Nullable;
import java.util.*;

/**
 * @author dsl
 */
public class DuplicatesFinder {
  private static final Logger LOG = Logger.getInstance(DuplicatesFinder.class);
  public static final Key<Pair<PsiVariable, PsiType>> PARAMETER = Key.create("PARAMETER");
  private final PsiElement[] myPattern;
  private final InputVariables myParameters;
  private final List<? extends PsiVariable> myOutputParameters;
  private final List<PsiElement> myPatternAsList;
  private boolean myMultipleExitPoints = false;
  @Nullable
  private final ReturnValue myReturnValue;

  public DuplicatesFinder(PsiElement[] pattern, InputVariables parameters, @Nullable ReturnValue returnValue, List<? extends PsiVariable> outputParameters) {
    myReturnValue = returnValue;
    LOG.assertTrue(pattern.length > 0);
    myPattern = pattern;
    myPatternAsList = Arrays.asList(myPattern);
    myParameters = parameters;
    myOutputParameters = outputParameters;

    PsiElement codeFragment = ControlFlowUtil.findCodeFragment(pattern[0]);
    try {
      ControlFlow controlFlow = ControlFlowFactory.getInstance(codeFragment.getProject()).getControlFlow(codeFragment, new LocalsControlFlowPolicy(codeFragment), false);

      int startOffset;
      int i = 0;
      do {
        startOffset = controlFlow.getStartOffset(pattern[i++]);
      }
      while (startOffset < 0 && i < pattern.length);

      int endOffset;
      int j = pattern.length - 1;
      do {
        endOffset = controlFlow.getEndOffset(pattern[j--]);
      }
      while (endOffset < 0 && j >= 0);

      IntList exitPoints = IntLists.newArrayList();
      Collection<PsiStatement> exitStatements = ControlFlowUtil.findExitPointsAndStatements(controlFlow, startOffset, endOffset, exitPoints,
          ControlFlowUtil.DEFAULT_EXIT_STATEMENTS_CLASSES);
      myMultipleExitPoints = exitPoints.size() > 1;

      if (myMultipleExitPoints) {
        myParameters.removeParametersUsedInExitsOnly(codeFragment, exitStatements, controlFlow, startOffset, endOffset);
      }
    } catch (AnalysisCanceledException ignored) {
    }
  }

  public DuplicatesFinder( PsiElement[] pattern, InputVariables psiParameters, List<? extends PsiVariable> psiVariables) {
    this(pattern, psiParameters, null, psiVariables);
  }


  public InputVariables getParameters() {
    return myParameters;
  }

  public PsiElement[] getPattern() {
    return myPattern;
  }

  @Nullable
  public ReturnValue getReturnValue() {
    return myReturnValue;
  }

  public List<Match> findDuplicates(PsiElement scope) {
    annotatePattern();
    ArrayList<Match> result = new ArrayList<Match>();
    findPatternOccurrences(result, scope);
    deannotatePattern();
    return result;
  }

  @Nullable
  public Match isDuplicate(PsiElement element, boolean ignoreParameterTypesAndPostVariableUsages) {
    annotatePattern();
    Match match = isDuplicateFragment(element, ignoreParameterTypesAndPostVariableUsages);
    deannotatePattern();
    return match;
  }

  private void annotatePattern() {
    for ( PsiElement patternComponent : myPattern) {
      patternComponent.accept(new JavaRecursiveElementWalkingVisitor() {
        @Override
        public void visitReferenceElement(PsiJavaCodeReferenceElement reference) {
          PsiElement element = reference.resolve();
          if (element instanceof PsiVariable) {
            PsiVariable variable = (PsiVariable) element;
            PsiType type = variable.getType();
            myParameters.annotateWithParameter(reference);
            if (myOutputParameters.contains(element)) {
              reference.putUserData(PARAMETER, Pair.create(variable, type));
            }
          }
          PsiElement qualifier = reference.getQualifier();
          if (qualifier != null) {
            qualifier.accept(this);
          }
        }
      });
    }
  }

  private void deannotatePattern() {
    for ( PsiElement patternComponent : myPattern) {
      patternComponent.accept(new JavaRecursiveElementWalkingVisitor() {
        @Override
        public void visitReferenceElement(PsiJavaCodeReferenceElement reference) {
          if (reference.getUserData(PARAMETER) != null) {
            reference.putUserData(PARAMETER, null);
          }
        }
      });
    }
  }

  private void findPatternOccurrences(List<Match> array, PsiElement scope) {
    PsiElement[] children = scope.getChildren();
    for (PsiElement child : children) {
      Match match = isDuplicateFragment(child, false);
      if (match != null) {
        array.add(match);
        continue;
      }
      findPatternOccurrences(array, child);
    }
  }


  @Nullable
  private Match isDuplicateFragment(PsiElement candidate, boolean ignoreParameterTypesAndPostVariableUsages) {
    if (isSelf(candidate)) {
      return null;
    }
    PsiElement sibling = candidate;
    ArrayList<PsiElement> candidates = new ArrayList<PsiElement>();
    for ( PsiElement element : myPattern) {
      if (sibling == null) {
        return null;
      }
      if (!canBeEquivalent(element, sibling)) {
        return null;
      }
      candidates.add(sibling);
      sibling = PsiTreeUtil.skipSiblingsForward(sibling, PsiWhiteSpace.class, PsiComment.class);
    }
    LOG.assertTrue(myPattern.length == candidates.size());
    if (myPattern.length == 1 && myPattern[0] instanceof PsiExpression) {
      if (candidates.get(0) instanceof PsiExpression) {
        PsiExpression candidateExpression = (PsiExpression) candidates.get(0);
        if (PsiUtil.isAccessedForWriting(candidateExpression)) {
          return null;
        }
        PsiType patternType = ((PsiExpression) myPattern[0]).getType();
        PsiType candidateType = candidateExpression.getType();
        PsiSubstitutor substitutor = PsiSubstitutor.EMPTY;
        PsiMethod method = PsiTreeUtil.getContextOfType(myPattern[0], PsiMethod.class);
        if (method != null) {
          PsiResolveHelper resolveHelper = JavaPsiFacade.getInstance(candidate.getProject()).getResolveHelper();
          substitutor = resolveHelper.inferTypeArguments(method.getTypeParameters(), new PsiType[]{patternType}, new PsiType[]{candidateType}, PsiUtil.getLanguageLevel(method));
        }
        if (!canTypesBeEquivalent(substitutor.substitute(patternType), candidateType)) {
          return null;
        }
      } else {
        return null;
      }

    }
    Match match = new Match(candidates.get(0), candidates.get(candidates.size() - 1), ignoreParameterTypesAndPostVariableUsages);
    for (int i = 0; i < myPattern.length; i++) {
      if (!matchPattern(myPattern[i], candidates.get(i), candidates, match)) {
        return null;
      }
    }

    if (!ignoreParameterTypesAndPostVariableUsages && checkPostVariableUsages(candidates, match)) {
      return null;
    }

    return match;
  }

  protected boolean isSelf(PsiElement candidate) {
    for (PsiElement pattern : myPattern) {
      if (PsiTreeUtil.isAncestor(pattern, candidate, false)) {
        return true;
      }
    }
    return false;
  }

  private boolean checkPostVariableUsages( ArrayList<PsiElement> candidates, Match match) {
    PsiElement codeFragment = ControlFlowUtil.findCodeFragment(candidates.get(0));
    try {
      ControlFlow controlFlow = ControlFlowFactory.getInstance(codeFragment.getProject()).getControlFlow(codeFragment, new LocalsControlFlowPolicy(codeFragment), false);

      int startOffset;
      int i = 0;
      do {
        startOffset = controlFlow.getStartOffset(candidates.get(i++));
      }
      while (startOffset < 0 && i < candidates.size());

      int endOffset;
      int j = candidates.size() - 1;
      do {
        endOffset = controlFlow.getEndOffset(candidates.get(j--));
      }
      while (endOffset < 0 && j >= 0);

      IntList exitPoints = IntLists.newArrayList();
      ControlFlowUtil.findExitPointsAndStatements(controlFlow, startOffset, endOffset, exitPoints, ControlFlowUtil.DEFAULT_EXIT_STATEMENTS_CLASSES);
      PsiVariable[] outVariables = ControlFlowUtil.getOutputVariables(controlFlow, startOffset, endOffset, exitPoints.toArray());

      if (outVariables.length > 0) {
        if (outVariables.length == 1) {
          ReturnValue returnValue = match.getReturnValue();
          if (returnValue == null) {
            returnValue = myReturnValue;
          }
          if (returnValue instanceof VariableReturnValue) {
            ReturnValue value = match.getOutputVariableValue(((VariableReturnValue) returnValue).getVariable());
            if (value != null) {
              if (value.isEquivalent(new VariableReturnValue(outVariables[0]))) {
                return false;
              }
              if (value instanceof ExpressionReturnValue) {
                PsiExpression expression = ((ExpressionReturnValue) value).getExpression();
                if (expression instanceof PsiReferenceExpression) {
                  PsiElement variable = ((PsiReferenceExpression) expression).resolve();
                  return variable == null || !PsiEquivalenceUtil.areElementsEquivalent(variable, outVariables[0]);
                }
              }
            }
          }
        }
        return true;
      }
    } catch (AnalysisCanceledException e) {
    }
    return false;
  }

  private static boolean canTypesBeEquivalent(PsiType type1, PsiType type2) {
    if (type1 == null || type2 == null) {
      return false;
    }
    if (!type2.isAssignableFrom(type1)) {
      if (type1 instanceof PsiImmediateClassType && type2 instanceof PsiImmediateClassType) {
        PsiClass psiClass1 = ((PsiImmediateClassType) type1).resolve();
        PsiClass psiClass2 = ((PsiImmediateClassType) type2).resolve();
        if (!(psiClass1 instanceof PsiAnonymousClass &&
            psiClass2 instanceof PsiAnonymousClass &&
            psiClass1.getManager().areElementsEquivalent(((PsiAnonymousClass) psiClass1).getBaseClassType().resolve(), ((PsiAnonymousClass) psiClass2).getBaseClassType().resolve()))) {
          return false;
        }
      } else {
        return false;
      }
    }
    return true;
  }

  private static boolean canBeEquivalent( PsiElement pattern, PsiElement candidate) {
    if (pattern instanceof PsiReturnStatement && candidate instanceof PsiExpressionStatement) {
      return true;
    }
    if (pattern instanceof PsiReturnStatement && candidate instanceof PsiDeclarationStatement) {
      return true;
    }
    if (pattern instanceof PsiThisExpression && candidate instanceof PsiReferenceExpression) {
      return true;
    }
    ASTNode node1 = pattern.getNode();
    ASTNode node2 = candidate.getNode();
    if (node1 == null || node2 == null) {
      return false;
    }
    return node1.getElementType() == node2.getElementType();
  }

  private boolean matchPattern(PsiElement pattern, PsiElement candidate, List<PsiElement> candidates, Match match) {
    if (pattern == null || candidate == null) {
      return pattern == candidate;
    }
    if (pattern.getUserData(PARAMETER) != null) {
      Pair<PsiVariable, PsiType> parameter = pattern.getUserData(PARAMETER);
      return match.putParameter(parameter, candidate);
    }

    if (!canBeEquivalent(pattern, candidate)) {
      return false; // Q : is it correct to check implementation classes?
    }

    if (pattern instanceof PsiExpressionList && candidate instanceof PsiExpressionList) { //check varargs
      PsiExpression[] expressions = ((PsiExpressionList) pattern).getExpressions();
      PsiExpression[] childExpressions = ((PsiExpressionList) candidate).getExpressions();
      if (expressions.length > 0 && expressions[expressions.length - 1] instanceof PsiReferenceExpression) {
        PsiElement resolved = ((PsiReferenceExpression) expressions[expressions.length - 1]).resolve();
        if (resolved instanceof PsiParameter && ((PsiParameter) resolved).getType() instanceof PsiEllipsisType) {
          for (int i = 0; i < expressions.length - 1; i++) {
            Pair<PsiVariable, PsiType> parameter = expressions[i].getUserData(PARAMETER);
            if (parameter == null) {
              if (!matchPattern(expressions[i], childExpressions[i], candidates, match)) {
                return false;
              }
            } else if (!match.putParameter(parameter, childExpressions[i])) {
              return false;
            }
          }
          Pair<PsiVariable, PsiType> param = expressions[expressions.length - 1].getUserData(PARAMETER);
          if (param == null) {
            return false;
          }
          for (int i = expressions.length - 1; i < childExpressions.length; i++) {
            if (!match.putParameter(param, childExpressions[i])) {
              return false;
            }
          }
          return true;
        }
      }
    }

    if (pattern instanceof PsiAssignmentExpression) {
      PsiExpression lExpression = ((PsiAssignmentExpression) pattern).getLExpression();
      if (lExpression.getType() instanceof PsiPrimitiveType &&
          lExpression instanceof PsiReferenceExpression &&
          ((PsiReferenceExpression) lExpression).resolve() instanceof PsiParameter) {
        return false;
      }
    } else if (pattern instanceof PsiPrefixExpression) {
      if (checkParameterModification(((PsiPrefixExpression) pattern).getOperand(), ((PsiPrefixExpression) pattern).getOperationTokenType(), ((PsiPrefixExpression) candidate).getOperand())) {
        return false;
      }
    } else if (pattern instanceof PsiPostfixExpression) {
      if (checkParameterModification(((PsiPostfixExpression) pattern).getOperand(), ((PsiPostfixExpression) pattern).getOperationTokenType(), ((PsiPostfixExpression) candidate).getOperand())) {
        return false;
      }
    }

    if (pattern instanceof PsiJavaCodeReferenceElement) {
      PsiElement resolveResult1 = ((PsiJavaCodeReferenceElement) pattern).resolve();
      PsiElement resolveResult2 = ((PsiJavaCodeReferenceElement) candidate).resolve();
      if (resolveResult1 instanceof PsiClass && resolveResult2 instanceof PsiClass) {
        return true;
      }
      if (isUnder(resolveResult1, myPatternAsList) && isUnder(resolveResult2, candidates)) {
        traverseParameter(resolveResult1, resolveResult2, match);
        return match.putDeclarationCorrespondence(resolveResult1, resolveResult2);
      }
      PsiElement qualifier2 = ((PsiJavaCodeReferenceElement) candidate).getQualifier();
      if (!equivalentResolve(resolveResult1, resolveResult2, qualifier2)) {
        return false;
      }
      PsiElement qualifier1 = ((PsiJavaCodeReferenceElement) pattern).getQualifier();
      if (qualifier1 instanceof PsiReferenceExpression && qualifier2 instanceof PsiReferenceExpression &&
          !match.areCorrespond(((PsiReferenceExpression) qualifier1).resolve(), ((PsiReferenceExpression) qualifier2).resolve())) {
        return false;
      }

      if (qualifier1 == null && qualifier2 == null) {
        PsiClass patternClass = RefactoringChangeUtil.getThisClass(pattern);
        PsiClass candidateClass = RefactoringChangeUtil.getThisClass(candidate);
        if (resolveResult1 == resolveResult2 && resolveResult1 instanceof PsiMember) {
          PsiClass containingClass = ((PsiMember) resolveResult1).getContainingClass();
          if (!InheritanceUtil.isInheritorOrSelf(candidateClass, patternClass, true) &&
              InheritanceUtil.isInheritorOrSelf(candidateClass, containingClass, true) &&
              InheritanceUtil.isInheritorOrSelf(patternClass, containingClass, true)) {
            return false;
          }
        }
      }

    }

    if (pattern instanceof PsiTypeCastExpression) {
      PsiTypeElement castTypeElement1 = ((PsiTypeCastExpression) pattern).getCastType();
      PsiTypeElement castTypeElement2 = ((PsiTypeCastExpression) candidate).getCastType();
      if (castTypeElement1 != null && castTypeElement2 != null) {
        PsiType type1 = TypeConversionUtil.erasure(castTypeElement1.getType());
        PsiType type2 = TypeConversionUtil.erasure(castTypeElement2.getType());
        if (!type1.equals(type2)) {
          return false;
        }
      }
    } else if (pattern instanceof PsiNewExpression) {
      PsiType type1 = ((PsiNewExpression) pattern).getType();
      PsiType type2 = ((PsiNewExpression) candidate).getType();
      if (type1 == null || type2 == null) {
        return false;
      }
      PsiJavaCodeReferenceElement classReference1 = ((PsiNewExpression) pattern).getClassReference();
      PsiJavaCodeReferenceElement classReference2 = ((PsiNewExpression) candidate).getClassReference();
      if (classReference1 != null && classReference2 != null) {
        PsiElement resolved1 = classReference1.resolve();
        PsiElement resolved2 = classReference2.resolve();
        if (!pattern.getManager().areElementsEquivalent(resolved1, resolved2)) {
          return false;
        }
      } else {
        if (!canTypesBeEquivalent(type1, type2)) {
          return false;
        }
      }
    } else if (pattern instanceof PsiClassObjectAccessExpression) {
      PsiTypeElement operand1 = ((PsiClassObjectAccessExpression) pattern).getOperand();
      PsiTypeElement operand2 = ((PsiClassObjectAccessExpression) candidate).getOperand();
      return operand1.getType().equals(operand2.getType());
    } else if (pattern instanceof PsiInstanceOfExpression) {
      PsiTypeElement operand1 = ((PsiInstanceOfExpression) pattern).getCheckType();
      PsiTypeElement operand2 = ((PsiInstanceOfExpression) candidate).getCheckType();
      if (operand1 == null || operand2 == null) {
        return false;
      }
      if (!operand1.getType().equals(operand2.getType())) {
        return false;
      }
    } else if (pattern instanceof PsiReturnStatement) {
      PsiReturnStatement patternReturnStatement = (PsiReturnStatement) pattern;
      return matchReturnStatement(patternReturnStatement, candidate, candidates, match);
    } else if (pattern instanceof PsiContinueStatement) {
      match.registerReturnValue(new ContinueReturnValue());
    } else if (pattern instanceof PsiBreakStatement) {
      match.registerReturnValue(new BreakReturnValue());
    } else if (pattern instanceof PsiMethodCallExpression) {
      PsiMethod patternMethod = ((PsiMethodCallExpression) pattern).resolveMethod();
      PsiMethod candidateMethod = ((PsiMethodCallExpression) candidate).resolveMethod();
      if (patternMethod != null && candidateMethod != null) {
        if (!MethodSignatureUtil.areSignaturesEqual(patternMethod, candidateMethod)) {
          return false;
        }
      }
    } else if (pattern instanceof PsiReferenceExpression) {
      PsiReferenceExpression patternRefExpr = (PsiReferenceExpression) pattern;
      PsiReferenceExpression candidateRefExpr = (PsiReferenceExpression) candidate;
      PsiExpression patternQualifier = patternRefExpr.getQualifierExpression();
      PsiExpression candidateQualifier = candidateRefExpr.getQualifierExpression();
      if (patternQualifier == null) {
        PsiClass contextClass = PsiTreeUtil.getContextOfType(pattern, PsiClass.class);
        if (candidateQualifier instanceof PsiReferenceExpression) {
          PsiElement resolved = ((PsiReferenceExpression) candidateQualifier).resolve();
          if (resolved instanceof PsiClass && contextClass != null && InheritanceUtil.isInheritorOrSelf(contextClass, (PsiClass) resolved, true)) {
            return true;
          }
        }
        return contextClass != null && match.registerInstanceExpression(candidateQualifier, contextClass);
      } else {
        if (candidateQualifier == null) {
          if (patternQualifier instanceof PsiThisExpression) {
            PsiJavaCodeReferenceElement qualifier = ((PsiThisExpression) patternQualifier).getQualifier();
            if (candidate instanceof PsiReferenceExpression) {
              PsiElement contextClass = qualifier == null ? PsiTreeUtil.getContextOfType(pattern, PsiClass.class) : qualifier.resolve();
              return contextClass instanceof PsiClass && match.registerInstanceExpression(((PsiReferenceExpression) candidate).getQualifierExpression(), (PsiClass) contextClass);
            }
          } else {
            PsiType type = patternQualifier.getType();
            PsiClass contextClass = type instanceof PsiClassType ? ((PsiClassType) type).resolve() : null;
            try {
              Pair<PsiVariable, PsiType> parameter = patternQualifier.getUserData(PARAMETER);

              if (parameter != null) {
                PsiClass thisClass = RefactoringChangeUtil.getThisClass(parameter.first);

                if (contextClass != null && InheritanceUtil.isInheritorOrSelf(thisClass, contextClass, true)) {
                  contextClass = thisClass;
                }
                PsiClass thisCandidate = RefactoringChangeUtil.getThisClass(candidate);
                if (thisCandidate != null && InheritanceUtil.isInheritorOrSelf(thisCandidate, contextClass, true)) {
                  contextClass = thisCandidate;
                }
                return contextClass != null && match.putParameter(parameter, RefactoringChangeUtil.createThisExpression(patternQualifier.getManager(), contextClass));
              } else if (patternQualifier instanceof PsiReferenceExpression) {
                PsiElement resolved = ((PsiReferenceExpression) patternQualifier).resolve();
                if (resolved instanceof PsiClass) {
                  PsiClass classContext = PsiTreeUtil.getContextOfType(candidate, PsiClass.class);
                  if (classContext != null && InheritanceUtil.isInheritorOrSelf(classContext, (PsiClass) resolved, true)) {
                    return true;
                  }
                }
              }

              return false;
            } catch (IncorrectOperationException e) {
              LOG.error(e);
            }
          }
        } else {
          if (patternQualifier instanceof PsiThisExpression && candidateQualifier instanceof PsiThisExpression) {
            PsiJavaCodeReferenceElement thisPatternQualifier = ((PsiThisExpression) patternQualifier).getQualifier();
            PsiElement patternContextClass = thisPatternQualifier == null ? PsiTreeUtil.getContextOfType(patternQualifier, PsiClass.class) : thisPatternQualifier.resolve();
            PsiJavaCodeReferenceElement thisCandidateQualifier = ((PsiThisExpression) candidateQualifier).getQualifier();
            PsiElement candidateContextClass = thisCandidateQualifier == null ? PsiTreeUtil.getContextOfType(candidateQualifier, PsiClass.class) : thisCandidateQualifier.resolve();
            return patternContextClass == candidateContextClass;
          }
        }
      }
    } else if (pattern instanceof PsiThisExpression) {
      PsiJavaCodeReferenceElement qualifier = ((PsiThisExpression) pattern).getQualifier();
      PsiElement contextClass = qualifier == null ? PsiTreeUtil.getContextOfType(pattern, PsiClass.class) : qualifier.resolve();
      if (candidate instanceof PsiReferenceExpression) {
        PsiElement parent = candidate.getParent();
        return parent instanceof PsiReferenceExpression && contextClass instanceof PsiClass && match.registerInstanceExpression(((PsiReferenceExpression) parent).getQualifierExpression(),
            (PsiClass) contextClass);
      } else if (candidate instanceof PsiThisExpression) {
        PsiJavaCodeReferenceElement candidateQualifier = ((PsiThisExpression) candidate).getQualifier();
        PsiElement candidateContextClass = candidateQualifier == null ? PsiTreeUtil.getContextOfType(candidate, PsiClass.class) : candidateQualifier.resolve();
        return contextClass == candidateContextClass;
      }
    } else if (pattern instanceof PsiSuperExpression) {
      PsiJavaCodeReferenceElement qualifier = ((PsiSuperExpression) pattern).getQualifier();
      PsiElement contextClass = qualifier == null ? PsiTreeUtil.getContextOfType(pattern, PsiClass.class) : qualifier.resolve();
      if (candidate instanceof PsiSuperExpression) {
        PsiJavaCodeReferenceElement candidateQualifier = ((PsiSuperExpression) candidate).getQualifier();
        return contextClass == (candidateQualifier != null ? candidateQualifier.resolve() : PsiTreeUtil.getContextOfType(candidate, PsiClass.class));
      }
    }

    PsiElement[] children1 = getFilteredChildren(pattern);
    PsiElement[] children2 = getFilteredChildren(candidate);
    if (children1.length != children2.length) {
      return false;
    }


    for (int i = 0; i < children1.length; i++) {
      PsiElement child1 = children1[i];
      PsiElement child2 = children2[i];
      if (!matchPattern(child1, child2, candidates, match)) {
        return false;
      }
    }

    if (children1.length == 0) {
      if (pattern.getParent() instanceof PsiVariable && ((PsiVariable) pattern.getParent()).getNameIdentifier() == pattern) {
        return match.putDeclarationCorrespondence(pattern.getParent(), candidate.getParent());
      }
      if (!pattern.textMatches(candidate)) {
        return false;
      }
    }

    return true;
  }

  private static boolean checkParameterModification( PsiExpression expression, IElementType sign, PsiExpression candidate) {
    if (expression instanceof PsiReferenceExpression && ((PsiReferenceExpression) expression).resolve() instanceof PsiParameter &&
        (sign.equals(JavaTokenType.MINUSMINUS) || sign.equals(JavaTokenType.PLUSPLUS))) {
      if (candidate instanceof PsiReferenceExpression && ((PsiReferenceExpression) candidate).resolve() instanceof PsiParameter) {
        return false;
      }
      return true;
    }
    return false;
  }

  private static void traverseParameter(PsiElement pattern, PsiElement candidate, Match match) {
    if (pattern == null || candidate == null) {
      return;
    }
    if (pattern.getUserData(PARAMETER) != null) {
      Pair<PsiVariable, PsiType> parameter = pattern.getUserData(PARAMETER);
      match.putParameter(parameter, candidate);
      return;
    }

    PsiElement[] children1 = getFilteredChildren(pattern);
    PsiElement[] children2 = getFilteredChildren(candidate);
    if (children1.length != children2.length) {
      return;
    }

    for (int i = 0; i < children1.length; i++) {
      PsiElement child1 = children1[i];
      PsiElement child2 = children2[i];
      traverseParameter(child1, child2, match);
    }
  }

  private boolean matchReturnStatement( PsiReturnStatement patternReturnStatement, PsiElement candidate, List<PsiElement> candidates, Match match) {
    if (candidate instanceof PsiExpressionStatement) {
      PsiExpression expression = ((PsiExpressionStatement) candidate).getExpression();
      if (expression instanceof PsiAssignmentExpression) {
        PsiExpression returnValue = patternReturnStatement.getReturnValue();
        PsiExpression rExpression = ((PsiAssignmentExpression) expression).getRExpression();
        if (!matchPattern(returnValue, rExpression, candidates, match)) {
          return false;
        }
        PsiExpression lExpression = ((PsiAssignmentExpression) expression).getLExpression();
        return match.registerReturnValue(new ExpressionReturnValue(lExpression));
      } else {
        return false;
      }
    } else if (candidate instanceof PsiDeclarationStatement) {
      PsiElement[] declaredElements = ((PsiDeclarationStatement) candidate).getDeclaredElements();
      if (declaredElements.length != 1) {
        return false;
      }
      if (!(declaredElements[0] instanceof PsiVariable)) {
        return false;
      }
      PsiVariable variable = (PsiVariable) declaredElements[0];
      if (!matchPattern(patternReturnStatement.getReturnValue(), variable.getInitializer(), candidates, match)) {
        return false;
      }
      return match.registerReturnValue(new VariableReturnValue(variable));
    } else if (candidate instanceof PsiReturnStatement) {
      PsiExpression returnValue = ((PsiReturnStatement) candidate).getReturnValue();
      if (myMultipleExitPoints) {
        return match.registerReturnValue(new ConditionalReturnStatementValue(returnValue));
      } else {
        PsiElement classOrLambda = PsiTreeUtil.getContextOfType(returnValue, PsiClass.class, PsiLambdaExpression.class);
        PsiElement commonParent = PsiTreeUtil.findCommonParent(match.getMatchStart(), match.getMatchEnd());
        if (classOrLambda == null || !PsiTreeUtil.isAncestor(commonParent, classOrLambda, false)) {
          if (returnValue != null && !match.registerReturnValue(ReturnStatementReturnValue.INSTANCE)) {
            return false; //do not register return value for return; statement
          }
        }
        return matchPattern(patternReturnStatement.getReturnValue(), returnValue, candidates, match);
      }
    } else {
      return false;
    }
  }

  private static boolean equivalentResolve( PsiElement resolveResult1, PsiElement resolveResult2, PsiElement qualifier2) {
    boolean b = Comparing.equal(resolveResult1, resolveResult2);
    if (b) {
      return b;
    }
    if (resolveResult1 instanceof PsiMethod && resolveResult2 instanceof PsiMethod) {
      PsiMethod method1 = (PsiMethod) resolveResult1;
      PsiMethod method2 = (PsiMethod) resolveResult2;
      if (ArrayUtil.find(method1.findSuperMethods(), method2) >= 0) {
        return true;
      }
      if (ArrayUtil.find(method2.findSuperMethods(), method1) >= 0) {
        return true;
      }

      if (method1.getName().equals(method2.getName())) {
        PsiClass class2 = method2.getContainingClass();
        if (qualifier2 instanceof PsiReferenceExpression) {
          PsiType type = ((PsiReferenceExpression) qualifier2).getType();
          if (type instanceof PsiClassType) {
            PsiClass resolvedClass = PsiUtil.resolveClassInType(type);
            if (!(resolvedClass instanceof PsiTypeParameter)) {
              class2 = resolvedClass;
            }
          }
        }

        if (class2 != null && PsiUtil.isAccessible(method1, class2, null)) {
          PsiMethod[] methods = class2.getAllMethods();
          if (ArrayUtil.find(methods, method1) != -1) {
            return true;
          }
        }
      }
      return false;
    } else {
      return false;
    }
  }

  private static boolean isUnder(PsiElement element, List<PsiElement> parents) {
    if (element == null) {
      return false;
    }
    for ( PsiElement parent : parents) {
      if (PsiTreeUtil.isAncestor(parent, element, false)) {
        return true;
      }
    }
    return false;
  }

  private static PsiElement[] getFilteredChildren(PsiElement element1) {
    PsiElement[] children1 = element1.getChildren();
    ArrayList<PsiElement> array = new ArrayList<PsiElement>();
    for (PsiElement child : children1) {
      if (!(child instanceof PsiWhiteSpace) && !(child instanceof PsiComment)) {
        if (child instanceof PsiBlockStatement) {
          Collections.addAll(array, getFilteredChildren(child));
          continue;
        } else if (child instanceof PsiCodeBlock) {
          PsiStatement[] statements = ((PsiCodeBlock) child).getStatements();
          if (statements.length == 1) {
            array.add(statements[0]);
            continue;
          }
        }
        array.add(child);
      }
    }
    return PsiUtilCore.toPsiElementArray(array);
  }
}
