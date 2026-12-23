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
package com.intellij.java.impl.refactoring.util;

import com.intellij.java.language.codeInsight.daemon.impl.analysis.JavaGenericsUtil;
import com.intellij.java.language.impl.codeInsight.ChangeContextUtil;
import com.intellij.java.language.impl.psi.PsiDiamondTypeImpl;
import com.intellij.java.language.impl.refactoring.util.RefactoringChangeUtil;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.RedundantCastUtil;
import com.intellij.java.language.psi.util.TypeConversionUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.application.progress.ProgressManager;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiManager;
import consulo.language.psi.PsiReference;
import consulo.language.psi.PsiWhiteSpace;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.logging.Logger;
import consulo.util.lang.Comparing;
import consulo.util.lang.StringUtil;

import java.util.*;

/**
 * @author ven
 */
public class InlineUtil {
  private static final Logger LOG = Logger.getInstance(InlineUtil.class);

  private InlineUtil() {
  }

  @RequiredWriteAction
  public static PsiExpression inlineVariable(PsiVariable variable, PsiExpression initializer, PsiJavaCodeReferenceElement ref)
      throws IncorrectOperationException {
    PsiManager manager = initializer.getManager();

    PsiClass thisClass = RefactoringChangeUtil.getThisClass(initializer);
    PsiClass refParent = RefactoringChangeUtil.getThisClass(ref);
    boolean insertCastWhenUnchecked = ref.getParent() instanceof PsiForeachStatement;
    PsiType varType = variable.getType();
    initializer = RefactoringUtil.convertInitializerToNormalExpression(initializer, varType);

    ChangeContextUtil.encodeContextInfo(initializer, false);
    PsiExpression expr = (PsiExpression) replaceDiamondWithInferredTypesIfNeeded(initializer, ref);
    PsiType exprType = expr.getType();
    if (exprType != null && (!varType.equals(exprType) && (varType instanceof PsiPrimitiveType || exprType instanceof PsiPrimitiveType)
        || !TypeConversionUtil.isAssignable(varType, exprType)
        || insertCastWhenUnchecked && JavaGenericsUtil.isRawToGeneric(varType, exprType))) {
      boolean matchedTypes = false;
      //try explicit type arguments
      PsiElementFactory elementFactory = JavaPsiFacade.getInstance(manager.getProject()).getElementFactory();
      if (expr instanceof PsiCallExpression && ((PsiCallExpression) expr).getTypeArguments().length == 0) {
        JavaResolveResult resolveResult = ((PsiCallExpression) initializer).resolveMethodGenerics();
        PsiElement resolved = resolveResult.getElement();
        if (resolved instanceof PsiMethod) {
          PsiTypeParameter[] typeParameters = ((PsiMethod) resolved).getTypeParameters();
          if (typeParameters.length > 0) {
            PsiCallExpression copy = (PsiCallExpression) expr.copy();
            for (PsiTypeParameter typeParameter : typeParameters) {
              PsiType substituted = resolveResult.getSubstitutor().substitute(typeParameter);
              if (substituted == null) break;
              copy.getTypeArgumentList().add(elementFactory.createTypeElement(substituted));
            }
            if (varType.equals(copy.getType())) {
              ((PsiCallExpression) expr).getTypeArgumentList().replace(copy.getTypeArgumentList());
              if (expr instanceof PsiMethodCallExpression) {
                PsiReferenceExpression methodExpression = ((PsiMethodCallExpression) expr).getMethodExpression();
                PsiExpression qualifierExpression = methodExpression.getQualifierExpression();
                if (qualifierExpression == null) {
                  PsiMethod method = (PsiMethod) resolved;
                  PsiClass containingClass = method.getContainingClass();
                  LOG.assertTrue(containingClass != null);
                  if (method.isStatic()) {
                    methodExpression.setQualifierExpression(elementFactory.createReferenceExpression(containingClass));
                  } else {
                    methodExpression.setQualifierExpression(createThisExpression(manager, thisClass, refParent));
                  }
                }
              }
              matchedTypes = true;
            }
          }
        }
      }

      if (!matchedTypes) {
        if (varType instanceof PsiEllipsisType ellipsisType && ellipsisType.getComponentType().equals(exprType)) { //convert vararg to array
          PsiExpressionList argumentList = PsiTreeUtil.getParentOfType(expr, PsiExpressionList.class);
          LOG.assertTrue(argumentList != null);
          PsiExpression[] arguments = argumentList.getExpressions();

          StringBuilder builder = new StringBuilder("new ");
          builder.append(exprType.getCanonicalText());
          builder.append("[]{");
          builder.append(StringUtil.join(Arrays.asList(arguments), PsiElement::getText, ","));
          builder.append('}');

          expr.replace(JavaPsiFacade.getInstance(manager.getProject()).getElementFactory().createExpressionFromText(builder.toString(), argumentList));
        } else {
          //try cast
          PsiTypeCastExpression cast = (PsiTypeCastExpression) elementFactory.createExpressionFromText("(t)a", null);
          PsiTypeElement castTypeElement = cast.getCastType();
          assert castTypeElement != null;
          castTypeElement.replace(variable.getTypeElement());
          PsiExpression operand = cast.getOperand();
          assert operand != null;
          operand.replace(expr);
          PsiExpression exprCopy = (PsiExpression) expr.copy();
          cast = (PsiTypeCastExpression) expr.replace(cast);
          if (!RedundantCastUtil.isCastRedundant(cast)) {
            expr = cast;
          } else {
            PsiElement toReplace = cast;
            while (toReplace.getParent() instanceof PsiParenthesizedExpression) {
              toReplace = toReplace.getParent();
            }
            expr = (PsiExpression) toReplace.replace(exprCopy);
          }
        }
      }
    } else if (exprType instanceof PsiLambdaExpressionType lambda) {
      expr = surroundWithCast(variable, expr, lambda.getExpression());
    } else if (exprType instanceof PsiMethodReferenceType methodRef) {
      expr = surroundWithCast(variable, expr, methodRef.getExpression());
    }

    ChangeContextUtil.clearContextInfo(initializer);

    PsiThisExpression thisAccessExpr = createThisExpression(manager, thisClass, refParent);

    return (PsiExpression) ChangeContextUtil.decodeContextInfo(expr, thisClass, thisAccessExpr);
  }

  @RequiredWriteAction
  private static PsiExpression surroundWithCast(PsiVariable variable, PsiExpression expr, PsiExpression expression) {
    PsiElement parent = expression.getParent();
    if (parent instanceof PsiReferenceExpression || parent instanceof PsiExpressionList) {
      PsiTypeCastExpression cast = (PsiTypeCastExpression) JavaPsiFacade.getElementFactory(expr.getProject()).createExpressionFromText("(t)a", null);
      PsiTypeElement castTypeElement = cast.getCastType();
      assert castTypeElement != null;
      castTypeElement.replace(Objects.requireNonNull(variable.getTypeElement()));
      PsiExpression operand = cast.getOperand();
      assert operand != null;
      operand.replace(expr);
      PsiTypeCastExpression typeCastReplacement = (PsiTypeCastExpression) expr.replace(cast);
      expr = typeCastReplacement;
      if (RedundantCastUtil.isCastRedundant(typeCastReplacement)) {
        expr = (PsiExpression) typeCastReplacement.replace(Objects.requireNonNull(typeCastReplacement.getOperand()));
      }
    }
    return expr;
  }

  @RequiredWriteAction
  private static PsiThisExpression createThisExpression(PsiManager manager, PsiClass thisClass, PsiClass refParent) {
    PsiThisExpression thisAccessExpr = null;
    if (Objects.equals(thisClass, refParent)) {
      thisAccessExpr = RefactoringChangeUtil.createThisExpression(manager, null);
    } else if (!(thisClass instanceof PsiAnonymousClass)) {
      thisAccessExpr = RefactoringChangeUtil.createThisExpression(manager, thisClass);
    }
    return thisAccessExpr;
  }

  @RequiredWriteAction
  public static void tryToInlineArrayCreationForVarargs(PsiExpression expr) {
    if (expr instanceof PsiNewExpression newExpr
      && newExpr.getArrayInitializer() != null
      && expr.getParent() instanceof PsiExpressionList exprList
      && exprList.getParent() instanceof PsiCall call
      && isSafeToInlineVarargsArgument(call)) {
      inlineArrayCreationForVarargs(newExpr);
    }
  }

  @RequiredWriteAction
  public static void inlineArrayCreationForVarargs(PsiNewExpression arrayCreation) {
    PsiExpressionList argumentList = (PsiExpressionList) arrayCreation.getParent();
    if (argumentList == null) return;
    PsiExpression[] args = argumentList.getExpressions();
    PsiArrayInitializerExpression arrayInitializer = arrayCreation.getArrayInitializer();
    try {
      if (arrayInitializer == null) {
        arrayCreation.delete();
        return;
      }

      PsiExpression[] initializers = arrayInitializer.getInitializers();
      if (initializers.length > 0) {
        PsiElement lastInitializerSibling = initializers[initializers.length - 1];
        while (lastInitializerSibling != null) {
          PsiElement nextSibling = lastInitializerSibling.getNextSibling();
          if (nextSibling == null) {
            break;
          }
          if (nextSibling.getNode().getElementType() == JavaTokenType.RBRACE) break;
          lastInitializerSibling = nextSibling;
        }
        if (lastInitializerSibling instanceof PsiWhiteSpace) {
          lastInitializerSibling = PsiTreeUtil.skipSiblingsBackward(lastInitializerSibling, PsiWhiteSpace.class);
        }
        if (lastInitializerSibling.getNode().getElementType() == JavaTokenType.COMMA) {
          lastInitializerSibling = lastInitializerSibling.getPrevSibling();
        }
        argumentList.addRange(initializers[0], lastInitializerSibling);
      }
      args[args.length - 1].delete();
    } catch (IncorrectOperationException e) {
      LOG.error(e);
    }
  }

  @RequiredWriteAction
  private static boolean isSafeToInlineVarargsArgument(PsiCall expression) {
    JavaResolveResult resolveResult = expression.resolveMethodGenerics();
    PsiSubstitutor substitutor = resolveResult.getSubstitutor();
    if (resolveResult.getElement() instanceof PsiMethod method && method.isVarArgs()) {
      PsiParameter[] parameters = method.getParameterList().getParameters();
      PsiExpressionList argumentList = expression.getArgumentList();
      if (argumentList != null) {
        PsiExpression[] args = argumentList.getExpressions();
        if (parameters.length == args.length) {
          PsiExpression lastArg = args[args.length - 1];
          PsiParameter lastParameter = parameters[args.length - 1];
          if (lastArg instanceof PsiNewExpression newExpr && lastParameter.getType() instanceof PsiEllipsisType ellipsisType) {
            PsiType lastArgType = newExpr.getType();
            if (lastArgType != null && substitutor.substitute(ellipsisType.toArrayType()).isAssignableFrom(lastArgType)) {
              PsiArrayInitializerExpression arrayInitializer = newExpr.getArrayInitializer();
              PsiExpression[] initializers = arrayInitializer != null ? arrayInitializer.getInitializers() : PsiExpression.EMPTY_ARRAY;
              if (isSafeToFlatten(expression, method, initializers)) {
                return true;
              }
            }
          }
        }
      }
    }

    return false;
  }

  @RequiredWriteAction
  private static boolean isSafeToFlatten(PsiCall callExpression, PsiMethod oldRefMethod, PsiExpression[] arrayElements) {
    PsiCall copy = (PsiCall) callExpression.copy();
    PsiExpressionList copyArgumentList = copy.getArgumentList();
    LOG.assertTrue(copyArgumentList != null);
    PsiExpression[] args = copyArgumentList.getExpressions();
    try {
      args[args.length - 1].delete();
      if (arrayElements.length > 0) {
        copyArgumentList.addRange(arrayElements[0], arrayElements[arrayElements.length - 1]);
      }
      return copy.resolveMethod() == oldRefMethod;
    } catch (IncorrectOperationException e) {
      return false;
    }
  }

  public static boolean allUsagesAreTailCalls(PsiMethod method) {
    boolean[] allTailCalls = new boolean[1];
    boolean result = ProgressManager.getInstance().runProcessWithProgressSynchronously(
      (Runnable) () -> allTailCalls[0] = allUsagesAreTailCallsInReadAction(method),
      RefactoringLocalize.inlineMethodCheckingTailCallsProgress().get(),
      true,
      method.getProject()
    );
    return result && allTailCalls[0];
  }

  /**
   * {@link #allUsagesAreTailCalls} in the current read action and progress, for a caller which already searches in the
   * background.
   */
  @RequiredReadAction
  public static boolean allUsagesAreTailCallsInReadAction(PsiMethod method) {
    return ReferencesSearch.search(method).forEach(psiReference -> {
      ProgressManager.checkCanceled();
      return getTailCallType(psiReference) != TailCallType.None;
    });
  }

  @RequiredReadAction
  public static TailCallType getTailCallType(PsiReference psiReference) {
    PsiElement element = psiReference.getElement();
    PsiExpression methodCall = PsiTreeUtil.getParentOfType(element, PsiMethodCallExpression.class);
    if (methodCall == null) return TailCallType.None;
    if (methodCall.getParent() instanceof PsiReturnStatement) return TailCallType.Return;
    if (methodCall.getParent() instanceof PsiExpressionStatement) {
      PsiStatement callStatement = (PsiStatement) methodCall.getParent();
      PsiMethod callerMethod = PsiTreeUtil.getParentOfType(callStatement, PsiMethod.class);
      if (callerMethod != null) {
        PsiStatement[] psiStatements = callerMethod.getBody().getStatements();
        return psiStatements.length > 0 && callStatement == psiStatements[psiStatements.length - 1] ? TailCallType.Simple : TailCallType.None;
      }
    }
    return TailCallType.None;
  }

  @RequiredWriteAction
  public static void substituteTypeParams(PsiElement scope, final PsiSubstitutor substitutor, final PsiElementFactory factory) {
    final Map<PsiElement, PsiElement> replacement = new HashMap<>();
    scope.accept(new JavaRecursiveElementVisitor() {
      @Override
      public void visitTypeElement(PsiTypeElement typeElement) {
        super.visitTypeElement(typeElement);
        PsiType type = typeElement.getType();
        if (type instanceof PsiClassType) {
          JavaResolveResult resolveResult = ((PsiClassType) type).resolveGenerics();
          PsiElement resolved = resolveResult.getElement();
          if (resolved instanceof PsiTypeParameter) {
            PsiType newType = resolveResult.getSubstitutor().putAll(substitutor).substitute((PsiTypeParameter) resolved);
            if (newType == null) {
              newType = PsiType.getJavaLangObject(resolved.getManager(), resolved.getResolveScope());
            }
            try {
              replacement.put(typeElement, factory.createTypeElement(newType));
            } catch (IncorrectOperationException e) {
              LOG.error(e);
            }
          }
        }
      }
    });
    for (PsiElement element : replacement.keySet()) {
      if (element.isValid()) {
        element.replace(replacement.get(element));
      }
    }
  }

  @RequiredWriteAction
  private static PsiElement replaceDiamondWithInferredTypesIfNeeded(PsiExpression initializer, PsiElement ref) {
    if (initializer instanceof PsiNewExpression newExpr) {
      PsiJavaCodeReferenceElement classReference = newExpr.getClassOrAnonymousClassReference();
      if (classReference != null) {
        PsiReferenceParameterList parameterList = classReference.getParameterList();
        if (parameterList != null) {
          PsiTypeElement[] typeParameterElements = parameterList.getTypeParameterElements();
          if (typeParameterElements.length == 1) {
            PsiType type = typeParameterElements[0].getType();
            if (type instanceof PsiDiamondType) {
              PsiDiamondType.DiamondInferenceResult inferenceResult = ((PsiDiamondType) type).resolveInferredTypes();
              if (inferenceResult.getErrorMessage() == null) {
                PsiElement copy = ref.copy();
                PsiElement parent = ref.replace(newExpr);
                PsiDiamondType.DiamondInferenceResult result = PsiDiamondTypeImpl.resolveInferredTypes(newExpr, parent);
                ref = parent.replace(copy);
                if (!result.equals(inferenceResult)) {
                  String inferredTypeText = StringUtil.join(inferenceResult.getTypes(), PsiType::getCanonicalText, ", ");
                  PsiExpressionList argumentList = newExpr.getArgumentList();
                  if (argumentList != null) {
                    PsiExpression expression = JavaPsiFacade.getElementFactory(newExpr.getProject())
                        .createExpressionFromText("new " + classReference.getReferenceName() + "<" + inferredTypeText + ">" + argumentList.getText(), newExpr);
                    return ref.replace(expression);
                  }
                }
              }
            }
          }
        }
      }
    }
    return ref.replace(initializer);
  }

  public enum TailCallType {
    None, Simple, Return
  }
}
