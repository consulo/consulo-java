/*
 * Copyright 2003-2017 Dave Griffith, Bas Leijdekkers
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
import com.intellij.java.analysis.impl.codeInspection.dataFlow.java.inst.MethodCallInstruction;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.InheritanceUtil;
import com.intellij.java.language.psi.util.MethodSignatureUtil;
import com.intellij.java.language.psi.util.PsiUtil;
import com.siyeh.HardcodedMethodConstants;
import consulo.language.psi.PsiElement;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.util.collection.ArrayUtil;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static consulo.util.lang.ObjectUtil.tryCast;

public class MethodCallUtils {
    /**
     * @noinspection StaticCollection
     */
    private static final Set<String> regexMethodNames = new HashSet<>(5);

    static {
        regexMethodNames.add("compile");
        regexMethodNames.add("matches");
        regexMethodNames.add("replaceFirst");
        regexMethodNames.add("replaceAll");
        regexMethodNames.add("split");
    }

    private MethodCallUtils() {
    }

    @Nullable
    public static String getMethodName(PsiMethodCallExpression expression) {
        PsiReferenceExpression method = expression.getMethodExpression();
        return method.getReferenceName();
    }

    @Nullable
    public static PsiType getTargetType(PsiMethodCallExpression expression) {
        PsiReferenceExpression methodExpression = expression.getMethodExpression();
        PsiExpression qualifierExpression = methodExpression.getQualifierExpression();
        if (qualifierExpression == null) {
            return null;
        }
        return qualifierExpression.getType();
    }

    public static boolean isCompareToCall(PsiMethodCallExpression expression) {
        PsiReferenceExpression methodExpression = expression.getMethodExpression();
        if (!HardcodedMethodConstants.COMPARE_TO.equals(methodExpression.getReferenceName())) {
            return false;
        }
        PsiMethod method = expression.resolveMethod();
        return MethodUtils.isCompareTo(method);
    }

    public static boolean isCompareToIgnoreCaseCall(PsiMethodCallExpression expression) {
        PsiReferenceExpression methodExpression = expression.getMethodExpression();
        if (!"compareToIgnoreCase".equals(methodExpression.getReferenceName())) {
            return false;
        }
        PsiMethod method = expression.resolveMethod();
        return MethodUtils.isCompareToIgnoreCase(method);
    }

    public static boolean isEqualsCall(PsiMethodCallExpression expression) {
        PsiReferenceExpression methodExpression = expression.getMethodExpression();
        String name = methodExpression.getReferenceName();
        if (!HardcodedMethodConstants.EQUALS.equals(name)) {
            return false;
        }
        PsiMethod method = expression.resolveMethod();
        return MethodUtils.isEquals(method);
    }

    public static boolean isEqualsIgnoreCaseCall(PsiMethodCallExpression expression) {
        PsiReferenceExpression methodExpression = expression.getMethodExpression();
        String name = methodExpression.getReferenceName();
        if (!HardcodedMethodConstants.EQUALS_IGNORE_CASE.equals(name)) {
            return false;
        }
        PsiMethod method = expression.resolveMethod();
        return MethodUtils.isEqualsIgnoreCase(method);
    }

    public static boolean isSimpleCallToMethod(
        PsiMethodCallExpression expression,
        @Nullable String calledOnClassName,
        @Nullable PsiType returnType,
        @Nullable String methodName,
        @Nullable String... parameterTypeStrings
    ) {
        if (parameterTypeStrings == null) {
            return isCallToMethod(expression, calledOnClassName, returnType, methodName, (PsiType[]) null);
        }
        JavaPsiFacade psiFacade = JavaPsiFacade.getInstance(expression.getProject());
        PsiElementFactory factory = psiFacade.getElementFactory();
        PsiType[] parameterTypes = PsiType.createArray(parameterTypeStrings.length);
        GlobalSearchScope scope = expression.getResolveScope();
        for (int i = 0; i < parameterTypeStrings.length; i++) {
            String parameterTypeString = parameterTypeStrings[i];
            parameterTypes[i] = factory.createTypeByFQClassName(parameterTypeString, scope);
        }
        return isCallToMethod(expression, calledOnClassName, returnType, methodName, parameterTypes);
    }

    public static boolean isCallToStaticMethod(
        PsiMethodCallExpression expression,
        String calledOnClassName,
        String methodName,
        int parameterCount
    ) {
        PsiExpression[] args = expression.getArgumentList().getExpressions();
        if (!methodName.equals(getMethodName(expression)) || args.length < parameterCount) {
            return false;
        }
        PsiMethod method = expression.resolveMethod();
        if (method == null || !method.hasModifierProperty(PsiModifier.STATIC) || method.getParameterList()
            .getParametersCount() != parameterCount || !method.isVarArgs() && args.length !=
            parameterCount) {
            return false;
        }
        PsiClass aClass = method.getContainingClass();
        return aClass != null && calledOnClassName.equals(aClass.getQualifiedName());
    }

    public static boolean isCallToMethod(
        PsiMethodCallExpression expression,
        @Nullable String calledOnClassName,
        @Nullable PsiType returnType,
        @Nullable Pattern methodNamePattern,
        @Nullable PsiType... parameterTypes
    ) {
        PsiReferenceExpression methodExpression = expression.getMethodExpression();
        if (methodNamePattern != null) {
            String referenceName = methodExpression.getReferenceName();
            if (referenceName == null) {
                return false;
            }
            Matcher matcher = methodNamePattern.matcher(referenceName);
            if (!matcher.matches()) {
                return false;
            }
        }
        PsiMethod method = expression.resolveMethod();
        if (method == null) {
            return false;
        }
        if (calledOnClassName != null) {
            PsiExpression qualifier = methodExpression.getQualifierExpression();
            if (qualifier != null) {
                if (!TypeUtils.expressionHasTypeOrSubtype(qualifier, calledOnClassName)) {
                    return false;
                }
                return MethodUtils.methodMatches(method, null, returnType, methodNamePattern, parameterTypes);
            }
        }
        return MethodUtils.methodMatches(method, calledOnClassName, returnType, methodNamePattern, parameterTypes);
    }

    public static boolean isCallToMethod(
        PsiMethodCallExpression expression,
        @Nullable String calledOnClassName,
        @Nullable PsiType returnType,
        @Nullable String methodName,
        @Nullable PsiType... parameterTypes
    ) {
        PsiReferenceExpression methodExpression = expression.getMethodExpression();
        if (methodName != null) {
            String referenceName = methodExpression.getReferenceName();
            if (!methodName.equals(referenceName)) {
                return false;
            }
        }
        PsiMethod method = expression.resolveMethod();
        if (method == null) {
            return false;
        }
        return MethodUtils.methodMatches(method, calledOnClassName, returnType, methodName, parameterTypes);
    }

    public static boolean isCallToRegexMethod(PsiMethodCallExpression expression) {
        PsiReferenceExpression methodExpression = expression.getMethodExpression();
        String name = methodExpression.getReferenceName();
        if (!regexMethodNames.contains(name)) {
            return false;
        }
        PsiMethod method = expression.resolveMethod();
        if (method == null) {
            return false;
        }
        PsiClass containingClass = method.getContainingClass();
        if (containingClass == null) {
            return false;
        }
        String className = containingClass.getQualifiedName();
        return CommonClassNames.JAVA_LANG_STRING.equals(className) || "java.util.regex.Pattern".equals(className);
    }

    public static boolean isCallDuringObjectConstruction(PsiMethodCallExpression expression) {
        PsiMember member = PsiTreeUtil.getParentOfType(expression, PsiMember.class, true, PsiClass.class, PsiLambdaExpression.class);
        if (member == null) {
            return false;
        }
        PsiReferenceExpression methodExpression = expression.getMethodExpression();
        PsiExpression qualifier = methodExpression.getQualifierExpression();
        if (qualifier != null) {
            if (!(qualifier instanceof PsiThisExpression || qualifier instanceof PsiSuperExpression)) {
                return false;
            }
        }
        PsiClass containingClass = member.getContainingClass();
        if (containingClass == null || containingClass.hasModifierProperty(PsiModifier.FINAL)) {
            return false;
        }
        if (member instanceof PsiClassInitializer) {
            PsiClassInitializer classInitializer = (PsiClassInitializer) member;
            if (!classInitializer.hasModifierProperty(PsiModifier.STATIC)) {
                return true;
            }
        }
        else if (member instanceof PsiMethod) {
            PsiMethod method = (PsiMethod) member;
            if (method.isConstructor()) {
                return true;
            }
            if (CloneUtils.isClone(method)) {
                return true;
            }
            if (MethodUtils.simpleMethodMatches(method, null, "void", "readObject", "java.io.ObjectInputStream")) {
                return true;
            }
            return MethodUtils.simpleMethodMatches(method, null, "void", "readObjectNoData");
        }
        else if (member instanceof PsiField) {
            PsiField field = (PsiField) member;
            if (!field.hasModifierProperty(PsiModifier.STATIC)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isMethodCallOnVariable(
        PsiMethodCallExpression expression,
        PsiVariable variable,
        String methodName
    ) {
        PsiReferenceExpression methodExpression = expression.getMethodExpression();
        String name = methodExpression.getReferenceName();
        if (!methodName.equals(name)) {
            return false;
        }
        PsiExpression qualifier = ParenthesesUtils.stripParentheses(methodExpression.getQualifierExpression());
        if (!(qualifier instanceof PsiReferenceExpression)) {
            return false;
        }
        PsiReferenceExpression referenceExpression = (PsiReferenceExpression) qualifier;
        PsiElement element = referenceExpression.resolve();
        return variable.equals(element);
    }

    @Nullable
    public static PsiMethod findMethodWithReplacedArgument(
        PsiCall call,
        PsiExpression target,
        PsiExpression replacement
    ) {
        PsiExpressionList argumentList = call.getArgumentList();
        if (argumentList == null) {
            return null;
        }
        PsiExpression[] expressions = argumentList.getExpressions();
        int index = -1;
        for (int i = 0; i < expressions.length; i++) {
            PsiExpression expression = expressions[i];
            if (expression == target) {
                index = i;
            }
        }
        if (index < 0) {
            return null;
        }
        PsiCall copy = (PsiCall) call.copy();
        PsiExpressionList copyArgumentList = copy.getArgumentList();
        assert copyArgumentList != null;
        PsiExpression[] arguments = copyArgumentList.getExpressions();
        arguments[index].replace(replacement);
        if (call instanceof PsiEnumConstant) {
            PsiClass containingClass = ((PsiEnumConstant) call).getContainingClass();
            assert containingClass != null;
            JavaPsiFacade facade = JavaPsiFacade.getInstance(call.getProject());
            PsiClassType type = facade.getElementFactory().createType(containingClass);
            JavaResolveResult resolveResult = facade.getResolveHelper().resolveConstructor(type, copy.getArgumentList(), call);
            return (PsiMethod) resolveResult.getElement();
        }
        return copy.resolveMethod();
    }

    /**
     * Checks if the specified expression is an argument for any method call (skipping parentheses in between).
     * If the method call is found, checks if same method is called when argument is replaced with replacement.
     *
     * @param expression  the expression to check
     * @param replacement the replacement to replace expression with
     * @return true, if method was found and a different method was called with replacement. false, otherwise.
     */
    public static boolean isNecessaryForSurroundingMethodCall(PsiExpression expression, PsiExpression replacement) {
        PsiElement parent = expression.getParent();
        while (parent instanceof PsiParenthesizedExpression) {
            expression = (PsiExpression) parent;
            parent = parent.getParent();
        }
        if (!(parent instanceof PsiExpressionList)) {
            return false;
        }
        PsiElement grandParent = parent.getParent();
        if (!(grandParent instanceof PsiCall)) {
            return false;
        }
        PsiCall call = (PsiCall) grandParent;
        return call.resolveMethod() != findMethodWithReplacedArgument(call, expression, replacement);
    }

    public static boolean isSuperMethodCall(PsiMethodCallExpression expression, PsiMethod method) {
        PsiReferenceExpression methodExpression = expression.getMethodExpression();
        PsiExpression target = ParenthesesUtils.stripParentheses(methodExpression.getQualifierExpression());
        if (!(target instanceof PsiSuperExpression)) {
            return false;
        }
        PsiMethod targetMethod = expression.resolveMethod();
        return targetMethod != null && MethodSignatureUtil.isSuperMethod(targetMethod, method);
    }

    /**
     * Returns true if given method call is a var-arg call
     *
     * @param call a call to test
     * @return true if call is resolved to the var-arg method and var-arg form is actually used
     */
    public static boolean isVarArgCall(PsiCall call) {
        JavaResolveResult result = call.resolveMethodGenerics();
        PsiMethod method = tryCast(result.getElement(), PsiMethod.class);
        if (method == null || !method.isVarArgs()) {
            return false;
        }
        PsiSubstitutor substitutor = result.getSubstitutor();
        return MethodCallInstruction.isVarArgCall(
            method,
            substitutor,
            call.getArgumentList().getExpressions(),
            method.getParameterList().getParameters()
        );
    }

    public static boolean containsSuperMethodCall(PsiMethod method) {
        SuperCallVisitor visitor = new SuperCallVisitor(method);
        method.accept(visitor);
        return visitor.isSuperCallFound();
    }

    public static boolean callWithNonConstantString(
        PsiMethodCallExpression expression,
        boolean considerStaticFinalConstant,
        String className,
        String... methodNames
    ) {
        PsiReferenceExpression methodExpression = expression.getMethodExpression();
        String methodName = methodExpression.getReferenceName();
        boolean found = false;
        for (String name : methodNames) {
            if (name.equals(methodName)) {
                found = true;
                break;
            }
        }
        if (!found) {
            return false;
        }
        PsiMethod method = expression.resolveMethod();
        if (method == null) {
            return false;
        }
        PsiClass aClass = method.getContainingClass();
        if (aClass == null) {
            return false;
        }
        if (!InheritanceUtil.isInheritor(aClass, className)) {
            return false;
        }
        PsiExpressionList argumentList = expression.getArgumentList();
        PsiExpression argument = ParenthesesUtils.stripParentheses(ExpressionUtils.getFirstExpressionInList(argumentList));
        if (argument == null) {
            return false;
        }
        PsiType type = argument.getType();
        if (type == null || !type.equalsToText(CommonClassNames.JAVA_LANG_STRING)) {
            return false;
        }
        if (considerStaticFinalConstant && argument instanceof PsiReferenceExpression) {
            PsiReferenceExpression referenceExpression = (PsiReferenceExpression) argument;
            PsiElement target = referenceExpression.resolve();
            if (target instanceof PsiField) {
                PsiField field = (PsiField) target;
                if (field.hasModifierProperty(PsiModifier.STATIC) && field.hasModifierProperty(PsiModifier.FINAL)) {
                    return false;
                }
            }
        }
        return !PsiUtil.isConstantExpression(argument);
    }

    /**
     * For given method call, returns a qualifier if it's also a method call, or null otherwise
     *
     * @param methodCall call to check
     * @return a qualifier call
     */
    @Nullable
    public static PsiMethodCallExpression getQualifierMethodCall(PsiMethodCallExpression methodCall) {
        return tryCast(
            PsiUtil.skipParenthesizedExprDown(methodCall.getMethodExpression().getQualifierExpression()),
            PsiMethodCallExpression.class
        );
    }


    /**
     * Returns a method/constructor parameter which corresponds to given argument
     *
     * @param argument an argument to find the corresponding parameter
     * @return a parameter or null if supplied expression is not a call argument, call is not resolved or expression is a var-arg
     * argument.
     */
    @Nullable
    public static PsiParameter getParameterForArgument(PsiExpression argument) {
        PsiExpressionList argList = tryCast(argument.getParent(), PsiExpressionList.class);
        if (argList == null) {
            return null;
        }
        PsiElement parent = argList.getParent();
        if (parent instanceof PsiAnonymousClass) {
            parent = parent.getParent();
        }
        PsiCall call = tryCast(parent, PsiCall.class);
        if (call == null) {
            return null;
        }
        PsiExpression[] args = argList.getExpressions();
        int index = ArrayUtil.indexOf(args, argument);
        if (index == -1) {
            return null;
        }
        PsiMethod method = call.resolveMethod();
        if (method == null) {
            return null;
        }
        PsiParameter[] parameters = method.getParameterList().getParameters();
        if (index >= parameters.length) {
            return null;
        }
        if (isVarArgCall(call) && index >= parameters.length - 1) {
            return null;
        }
        return parameters[index];
    }

    private static class SuperCallVisitor extends JavaRecursiveElementWalkingVisitor {
        private final PsiMethod myMethod;
        private boolean mySuperCallFound;

        public SuperCallVisitor(PsiMethod method) {
            this.myMethod = method;
        }

        @Override
        public void visitElement(PsiElement element) {
            if (!mySuperCallFound) {
                super.visitElement(element);
            }
        }

        @Override
        public void visitClass(PsiClass aClass) {
            // anonymous and inner classes inside methods are visited to reduce false positives
            super.visitClass(aClass);
        }

        @Override
        public void visitLambdaExpression(PsiLambdaExpression expression) {
            // lambda's are visited to reduce false positives
            super.visitLambdaExpression(expression);
        }

        @Override
        public void visitIfStatement(PsiIfStatement statement) {
            PsiExpression condition = statement.getCondition();
            Object result = ExpressionUtils.computeConstantExpression(condition);
            if (result != null && result.equals(Boolean.FALSE)) {
                return;
            }
            super.visitIfStatement(statement);
        }

        @Override
        public void visitMethodCallExpression(PsiMethodCallExpression expression) {
            if (mySuperCallFound) {
                return;
            }
            super.visitMethodCallExpression(expression);
            if (isSuperMethodCall(expression, myMethod)) {
                mySuperCallFound = true;
            }
        }

        @Override
        public void visitMethodReferenceExpression(PsiMethodReferenceExpression expression) {
            if (mySuperCallFound) {
                return;
            }
            PsiExpression qualifier = expression.getQualifierExpression();
            if (qualifier instanceof PsiSuperExpression) {
                PsiElement target = expression.resolve();
                if (target instanceof PsiMethod) {
                    if (MethodSignatureUtil.isSuperMethod((PsiMethod) target, myMethod)) {
                        mySuperCallFound = true;
                        return;
                    }
                }
            }
            super.visitMethodReferenceExpression(expression);
        }

        boolean isSuperCallFound() {
            return mySuperCallFound;
        }
    }
}