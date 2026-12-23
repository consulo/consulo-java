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
package com.intellij.java.impl.refactoring.util;

import com.intellij.java.analysis.impl.codeInsight.daemon.impl.analysis.HighlightControlFlowUtil;
import com.intellij.java.analysis.impl.codeInsight.daemon.impl.analysis.JavaHighlightUtil;
import com.intellij.java.impl.codeInsight.ExpectedTypeInfo;
import com.intellij.java.impl.codeInsight.ExpectedTypesProvider;
import com.intellij.java.impl.refactoring.PackageWrapper;
import com.intellij.java.impl.refactoring.introduceField.ElementToWorkOn;
import com.intellij.java.impl.refactoring.introduceVariable.IntroduceVariableBase;
import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.PsiElementFactory;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.codeStyle.VariableKind;
import com.intellij.java.language.psi.javadoc.PsiDocComment;
import com.intellij.java.language.psi.javadoc.PsiDocTag;
import com.intellij.java.language.psi.javadoc.PsiDocTagValue;
import com.intellij.java.language.psi.util.InheritanceUtil;
import com.intellij.java.language.psi.util.PsiUtil;
import com.intellij.java.language.psi.util.TypeConversionUtil;
import consulo.component.util.text.UniqueNameGenerator;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorColors;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.content.scope.SearchScope;
import consulo.document.RangeMarker;
import consulo.document.util.TextRange;
import consulo.language.ast.IElementType;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.editor.highlight.HighlightManager;
import consulo.language.psi.*;
import consulo.language.psi.scope.LocalSearchScope;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.logging.Logger;
import consulo.module.content.ProjectRootManager;
import consulo.project.Project;
import consulo.util.lang.Comparing;
import consulo.util.lang.Pair;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.function.Predicate;

public class RefactoringUtil {
    private static final Logger LOG = Logger.getInstance(RefactoringUtil.class);
    public static final int EXPR_COPY_SAFE = 0;
    public static final int EXPR_COPY_UNSAFE = 1;
    public static final int EXPR_COPY_PROHIBITED = 2;

    private RefactoringUtil() {
    }

    public static boolean isSourceRoot(PsiDirectory directory) {
        if (directory.getManager() == null) {
            return false;
        }
        Project project = directory.getProject();
        VirtualFile virtualFile = directory.getVirtualFile();
        VirtualFile sourceRootForFile = ProjectRootManager.getInstance(project).getFileIndex().getSourceRootForFile(virtualFile);
        return Comparing.equal(virtualFile, sourceRootForFile);
    }

    public static boolean isInStaticContext(PsiElement element, @Nullable PsiClass aClass) {
        return PsiUtil.getEnclosingStaticElement(element, aClass) != null;
    }

    public static boolean isResolvableType(PsiType type) {
        return type.accept(new PsiTypeVisitor<Boolean>() {
            @Override
            public Boolean visitPrimitiveType(PsiPrimitiveType primitiveType) {
                return Boolean.TRUE;
            }

            @Override
            public Boolean visitArrayType(PsiArrayType arrayType) {
                return arrayType.getComponentType().accept(this);
            }

            @Override
            public Boolean visitClassType(PsiClassType classType) {
                if (classType.resolve() == null) {
                    return Boolean.FALSE;
                }
                PsiType[] parameters = classType.getParameters();
                for (PsiType parameter : parameters) {
                    if (parameter != null && !parameter.accept(this)) {
                        return Boolean.FALSE;
                    }
                }

                return Boolean.TRUE;
            }

            @Override
            public Boolean visitWildcardType(PsiWildcardType wildcardType) {
                if (wildcardType.getBound() != null) {
                    return wildcardType.getBound().accept(this);
                }
                return Boolean.TRUE;
            }
        });
    }

    @RequiredWriteAction
    public static PsiElement replaceOccurenceWithFieldRef(PsiExpression occurrence, PsiField newField, PsiClass destinationClass)
        throws IncorrectOperationException {
        PsiManager manager = destinationClass.getManager();
        String fieldName = newField.getName();
        JavaPsiFacade facade = JavaPsiFacade.getInstance(manager.getProject());
        PsiElement element = occurrence.getUserData(ElementToWorkOn.PARENT);
        PsiVariable psiVariable = facade.getResolveHelper().resolveAccessibleReferencedVariable(fieldName, element != null ? element : occurrence);
        PsiElementFactory factory = facade.getElementFactory();
        if (psiVariable != null && psiVariable.equals(newField)) {
            return IntroduceVariableBase.replace(occurrence, factory.createExpressionFromText(fieldName, null), manager.getProject());
        }
        else {
            PsiReferenceExpression ref = (PsiReferenceExpression) factory.createExpressionFromText("this." + fieldName, null);
            if (!occurrence.isValid()) {
                return null;
            }
            if (newField.isStatic()) {
                ref.setQualifierExpression(factory.createReferenceExpression(destinationClass));
            }
            return IntroduceVariableBase.replace(occurrence, ref, manager.getProject());
        }
    }

    /**
     * @see com.intellij.psi.codeStyle.CodeStyleManager#suggestUniqueVariableName(String, com.intellij.psi.PsiElement, boolean)
     * Cannot use method from code style manager: a collision with fieldToReplace is not a collision
     */
    public static String suggestUniqueVariableName(String baseName, PsiElement place, PsiField fieldToReplace) {
        int index = 0;
        while (true) {
            final String name = index > 0 ? baseName + index : baseName;
            index++;
            PsiManager manager = place.getManager();
            PsiResolveHelper helper = JavaPsiFacade.getInstance(manager.getProject()).getResolveHelper();
            PsiVariable refVar = helper.resolveAccessibleReferencedVariable(name, place);
            if (refVar != null && !manager.areElementsEquivalent(refVar, fieldToReplace)) {
                continue;
            }
            class CancelException extends RuntimeException {
            }

            try {
                place.accept(new JavaRecursiveElementWalkingVisitor() {
                    @Override
                    public void visitClass(PsiClass aClass) {

                    }

                    @Override
                    @RequiredReadAction
                    public void visitVariable(PsiVariable variable) {
                        if (name.equals(variable.getName())) {
                            throw new CancelException();
                        }
                    }
                });
            }
            catch (CancelException e) {
                continue;
            }

            return name;
        }
    }

    @Nullable
    public static String suggestNewOverriderName(String oldOverriderName, String oldBaseName, String newBaseName) {
        if (oldOverriderName.equals(oldBaseName)) {
            return newBaseName;
        }
        int i;
        if (oldOverriderName.startsWith(oldBaseName)) {
            i = 0;
        }
        else {
            i = StringUtil.indexOfIgnoreCase(oldOverriderName, oldBaseName, 0);
        }
        if (i >= 0) {
            String newOverriderName = oldOverriderName.substring(0, i);
            if (Character.isUpperCase(oldOverriderName.charAt(i))) {
                newOverriderName += StringUtil.capitalize(newBaseName);
            }
            else {
                newOverriderName += newBaseName;
            }
            int j = i + oldBaseName.length();
            if (j < oldOverriderName.length()) {
                newOverriderName += oldOverriderName.substring(j);
            }

            return newOverriderName;
        }
        return null;
    }

    @RequiredReadAction
    public static boolean hasOnDemandStaticImport(PsiElement element, PsiClass aClass) {
        if (element.getContainingFile() instanceof PsiJavaFile) {
            PsiImportList importList = ((PsiJavaFile) element.getContainingFile()).getImportList();
            if (importList != null) {
                PsiImportStaticStatement[] importStaticStatements = importList.getImportStaticStatements();
                for (PsiImportStaticStatement stmt : importStaticStatements) {
                    if (stmt.isOnDemand() && stmt.resolveTargetClass() == aClass) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @RequiredReadAction
    public static boolean hasStaticImportOn(PsiElement expr, PsiMember member) {
        if (expr.getContainingFile() instanceof PsiJavaFile) {
            PsiImportList importList = ((PsiJavaFile) expr.getContainingFile()).getImportList();
            if (importList != null) {
                PsiImportStaticStatement[] importStaticStatements = importList.getImportStaticStatements();
                for (PsiImportStaticStatement stmt : importStaticStatements) {
                    PsiClass containingClass = member.getContainingClass();
                    String referenceName = stmt.getReferenceName();
                    if (!stmt.isOnDemand() && stmt.resolveTargetClass() == containingClass && Comparing.strEqual(referenceName, member.getName())) {
                        if (member instanceof PsiMethod) {
                            return containingClass.findMethodsByName(referenceName, false).length == 1;
                        }
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @RequiredWriteAction
    public static PsiElement replaceElementsWithMap(PsiElement replaceIn, Map<PsiElement, PsiElement> elementsToReplace) throws IncorrectOperationException {
        for (Map.Entry<PsiElement, PsiElement> e : elementsToReplace.entrySet()) {
            if (e.getKey() == replaceIn) {
                return e.getKey().replace(e.getValue());
            }
            e.getKey().replace(e.getValue());
        }
        return replaceIn;
    }

    public static PsiElement getVariableScope(PsiLocalVariable localVar) {
        if (!(localVar instanceof ImplicitVariable)) {
            return localVar.getParent().getParent();
        }
        else {
            return ((ImplicitVariable) localVar).getDeclarationScope();
        }
    }

    @RequiredReadAction
    public static PsiReturnStatement[] findReturnStatements(PsiMethod method) {
        ArrayList<PsiReturnStatement> vector = new ArrayList<>();
        PsiCodeBlock body = method.getBody();
        if (body != null) {
            addReturnStatements(vector, body);
        }
        return vector.toArray(new PsiReturnStatement[vector.size()]);
    }

    @RequiredReadAction
    private static void addReturnStatements(ArrayList<PsiReturnStatement> vector, PsiElement element) {
        if (element instanceof PsiReturnStatement) {
            vector.add((PsiReturnStatement) element);
        }
        else if (!(element instanceof PsiClass)) {
            PsiElement[] children = element.getChildren();
            for (PsiElement child : children) {
                addReturnStatements(vector, child);
            }
        }
    }

    public static PsiElement getParentStatement(PsiElement place, boolean skipScopingStatements) {
        PsiElement parent = place;
        while (!(parent instanceof PsiStatement)) {
            if (parent instanceof PsiExpression && parent.getParent() instanceof PsiLambdaExpression) {
                return parent;
            }
            parent = parent.getParent();
            if (parent == null) {
                return null;
            }
        }
        PsiElement parentStatement = parent;
        parent = parentStatement instanceof PsiStatement ? parentStatement : parentStatement.getParent();
        while (parent instanceof PsiStatement) {
            if (!skipScopingStatements && ((parent instanceof PsiForStatement && parentStatement == ((PsiForStatement) parent).getBody()) || (
                parent instanceof PsiForeachStatement && parentStatement == ((PsiForeachStatement) parent).getBody()) || (
                parent instanceof PsiWhileStatement && parentStatement == ((PsiWhileStatement) parent).getBody()) || (
                parent instanceof PsiIfStatement &&
                    (parentStatement == ((PsiIfStatement) parent).getThenBranch() || parentStatement == ((PsiIfStatement) parent).getElseBranch())))) {
                return parentStatement;
            }
            parentStatement = parent;
            parent = parent.getParent();
        }
        return parentStatement;
    }

    public static PsiElement getParentExpressionAnchorElement(PsiElement place) {
        PsiElement parent = place.getUserData(ElementToWorkOn.PARENT);
        if (place.getUserData(ElementToWorkOn.OUT_OF_CODE_BLOCK) != null) {
            return parent;
        }
        if (parent == null) {
            parent = place;
        }
        while (true) {
            if (isExpressionAnchorElement(parent)) {
                return parent;
            }
            parent = parent.getParent();
            if (parent == null) {
                return null;
            }
        }
    }

    public static boolean isExpressionAnchorElement(PsiElement element) {
        if (element instanceof PsiDeclarationStatement && element.getParent() instanceof PsiForStatement) {
            return false;
        }
        return element instanceof PsiStatement || element instanceof PsiClassInitializer || element instanceof PsiField ||
            element instanceof PsiMethod;
    }

    /**
     * @param expression
     * @return loop body if expression is part of some loop's condition or for loop's increment part
     * null otherwise
     */
    public static PsiElement getLoopForLoopCondition(PsiExpression expression) {
        PsiExpression outermost = expression;
        while (outermost.getParent() instanceof PsiExpression) {
            outermost = (PsiExpression) outermost.getParent();
        }
        if (outermost.getParent() instanceof PsiForStatement) {
            PsiForStatement forStatement = (PsiForStatement) outermost.getParent();
            if (forStatement.getCondition() == outermost) {
                return forStatement;
            }
            else {
                return null;
            }
        }
        if (outermost.getParent() instanceof PsiExpressionStatement && outermost.getParent().getParent() instanceof PsiForStatement) {
            PsiForStatement forStatement = (PsiForStatement) outermost.getParent().getParent();
            if (forStatement.getUpdate() == outermost.getParent()) {
                return forStatement;
            }
            else {
                return null;
            }
        }
        if (outermost.getParent() instanceof PsiWhileStatement) {
            return outermost.getParent();
        }
        if (outermost.getParent() instanceof PsiDoWhileStatement) {
            return outermost.getParent();
        }
        return null;
    }

    public static PsiClass getThisResolveClass(PsiReferenceExpression place) {
        JavaResolveResult resolveResult = place.advancedResolve(false);
        PsiElement scope = resolveResult.getCurrentFileResolveScope();
        if (scope instanceof PsiClass) {
            return (PsiClass) scope;
        }
        return null;
    }

    public static PsiCall getEnclosingConstructorCall(PsiJavaCodeReferenceElement ref) {
        PsiElement parent = ref.getParent();
        if (ref instanceof PsiReferenceExpression && parent instanceof PsiMethodCallExpression) {
            return (PsiCall) parent;
        }

        if (parent instanceof PsiAnonymousClass) {
            parent = parent.getParent();
        }

        return parent instanceof PsiNewExpression ? (PsiNewExpression) parent : null;
    }

    public static PsiMethod getEnclosingMethod(PsiElement element) {
        PsiElement container = PsiTreeUtil.getParentOfType(element, PsiMethod.class, PsiClass.class);
        return container instanceof PsiMethod ? (PsiMethod) container : null;
    }

    @RequiredWriteAction
    public static void renameVariableReferences(PsiVariable variable, String newName, SearchScope scope) throws IncorrectOperationException {
        renameVariableReferences(variable, newName, scope, false);
    }

    @RequiredWriteAction
    public static void renameVariableReferences(PsiVariable variable,
                                                String newName,
                                                SearchScope scope,
                                                boolean ignoreAccessScope) throws IncorrectOperationException {
        for (PsiReference reference : ReferencesSearch.search(variable, scope, ignoreAccessScope)) {
            reference.handleElementRename(newName);
        }
    }

    public static boolean canBeDeclaredFinal(PsiVariable variable) {
        LOG.assertTrue(variable instanceof PsiLocalVariable || variable instanceof PsiParameter);
        boolean isReassigned = HighlightControlFlowUtil
            .isReassigned(variable, new HashMap<>());
        return !isReassigned;
    }

    /**
     * removes a reference to the specified class from the reference list given
     *
     * @return if removed  - a reference to the class or null if there were no references to this class in the reference list
     */
    @RequiredWriteAction
    public static PsiJavaCodeReferenceElement removeFromReferenceList(PsiReferenceList refList, PsiClass aClass)
        throws IncorrectOperationException {
        PsiJavaCodeReferenceElement[] refs = refList.getReferenceElements();
        for (PsiJavaCodeReferenceElement ref : refs) {
            if (ref.isReferenceTo(aClass)) {
                PsiJavaCodeReferenceElement refCopy = (PsiJavaCodeReferenceElement) ref.copy();
                ref.delete();
                return refCopy;
            }
        }
        return null;
    }

    @RequiredReadAction
    public static PsiJavaCodeReferenceElement findReferenceToClass(PsiReferenceList refList, PsiClass aClass) {
        PsiJavaCodeReferenceElement[] refs = refList.getReferenceElements();
        for (PsiJavaCodeReferenceElement ref : refs) {
            if (ref.isReferenceTo(aClass)) {
                return ref;
            }
        }
        return null;
    }

    public static PsiType getTypeByExpressionWithExpectedType(PsiExpression expr) {
        PsiType type = getTypeByExpression(expr);
        if (type != null) {
            return type;
        }
        ExpectedTypeInfo[] expectedTypes = ExpectedTypesProvider.getInstance(expr.getProject()).getExpectedTypes(expr, false);
        if (expectedTypes.length == 1) {
            type = expectedTypes[0].getType();
            if (!type.equalsToText(CommonClassNames.JAVA_LANG_OBJECT)) {
                return type;
            }
        }
        return null;
    }

    public static PsiType getTypeByExpression(PsiExpression expr) {
        PsiElementFactory factory = JavaPsiFacade.getInstance(expr.getProject()).getElementFactory();
        return getTypeByExpression(expr, factory);
    }

    private static PsiType getTypeByExpression(PsiExpression expr, PsiElementFactory factory) {
        PsiType type = expr.getType();
        if (type == null) {
            if (expr instanceof PsiArrayInitializerExpression) {
                PsiExpression[] initializers = ((PsiArrayInitializerExpression) expr).getInitializers();
                if (initializers.length > 0) {
                    PsiType initType = getTypeByExpression(initializers[0]);
                    if (initType == null) {
                        return null;
                    }
                    return initType.createArrayType();
                }
            }

            if (expr instanceof PsiReferenceExpression && PsiUtil.isOnAssignmentLeftHand(expr)) {
                return getTypeByExpression(((PsiAssignmentExpression) expr.getParent()).getRExpression());
            }
            return null;
        }
        PsiClass refClass = PsiUtil.resolveClassInType(type);
        if (refClass instanceof PsiAnonymousClass) {
            type = ((PsiAnonymousClass) refClass).getBaseClassType();
        }
        if (PsiType.NULL.equals(type)) {
            ExpectedTypeInfo[] infos = ExpectedTypesProvider.getInstance(expr.getProject()).getExpectedTypes(expr, false);
            if (infos.length == 1) {
                type = infos[0].getType();
            }
            else {
                type = factory.createTypeByFQClassName(CommonClassNames.JAVA_LANG_OBJECT, expr.getResolveScope());
            }
        }

        return GenericsUtil.getVariableTypeByExpressionType(type);
    }

    public static boolean isAssignmentLHS(PsiElement element) {
        PsiElement parent = element.getParent();

        return parent instanceof PsiAssignmentExpression && element.equals(((PsiAssignmentExpression) parent).getLExpression()) ||
            isPlusPlusOrMinusMinus(parent);
    }

    public static boolean isPlusPlusOrMinusMinus(PsiElement element) {
        if (element instanceof PsiPrefixExpression) {
            return ((PsiPrefixExpression) element).getOperationTokenType() == JavaTokenType.PLUSPLUS ||
                ((PsiPrefixExpression) element).getOperationTokenType() == JavaTokenType.MINUSMINUS;
        }
        else if (element instanceof PsiPostfixExpression) {
            IElementType operandTokenType = ((PsiPostfixExpression) element).getOperationTokenType();
            return operandTokenType == JavaTokenType.PLUSPLUS || operandTokenType == JavaTokenType.MINUSMINUS;
        }
        else {
            return false;
        }
    }

    @RequiredWriteAction
    private static void removeFinalParameters(PsiMethod method) throws IncorrectOperationException {
        PsiParameterList paramList = method.getParameterList();
        PsiParameter[] params = paramList.getParameters();

        for (PsiParameter param : params) {
            if (param.hasModifierProperty(PsiModifier.FINAL)) {
                PsiUtil.setModifierProperty(param, PsiModifier.FINAL, false);
            }
        }
    }

    @RequiredReadAction
    public static PsiElement getAnchorElementForMultipleExpressions(PsiExpression[] occurrences, PsiElement scope) {
        PsiElement anchor = null;
        for (PsiExpression occurrence : occurrences) {
            if (scope != null && !PsiTreeUtil.isAncestor(scope, occurrence, false)) {
                continue;
            }
            PsiElement anchor1 = getParentExpressionAnchorElement(occurrence);
            if (anchor1 == null) {
                return null;
            }

            if (anchor == null) {
                anchor = anchor1;
            }
            else {
                PsiElement commonParent = PsiTreeUtil.findCommonParent(anchor, anchor1);
                if (commonParent == null || anchor.getTextRange() == null || anchor1.getTextRange() == null) {
                    return null;
                }
                PsiElement firstAnchor = anchor.getTextRange().getStartOffset() < anchor1.getTextRange().getStartOffset() ? anchor : anchor1;
                if (commonParent.equals(firstAnchor)) {
                    anchor = firstAnchor;
                }
                else {
                    if (commonParent instanceof PsiStatement) {
                        anchor = commonParent;
                    }
                    else {
                        PsiElement parent = firstAnchor;
                        while (!parent.getParent().equals(commonParent)) {
                            parent = parent.getParent();
                        }
                        PsiElement newAnchor = getParentExpressionAnchorElement(parent);
                        if (newAnchor != null) {
                            anchor = newAnchor;
                        }
                        else {
                            anchor = parent;
                        }
                    }
                }
            }
        }

        if (occurrences.length > 1 && anchor.getParent().getParent() instanceof PsiSwitchStatement) {
            PsiSwitchStatement switchStatement = (PsiSwitchStatement) anchor.getParent().getParent();
            if (switchStatement.getBody().equals(anchor.getParent())) {
                int startOffset = occurrences[0].getTextRange().getStartOffset();
                int endOffset = occurrences[occurrences.length - 1].getTextRange().getEndOffset();
                PsiStatement[] statements = switchStatement.getBody().getStatements();
                boolean isInDifferentCases = false;
                for (PsiStatement statement : statements) {
                    if (statement instanceof PsiSwitchLabelStatement) {
                        int caseOffset = statement.getTextRange().getStartOffset();
                        if (startOffset < caseOffset && caseOffset < endOffset) {
                            isInDifferentCases = true;
                            break;
                        }
                    }
                }
                if (isInDifferentCases) {
                    anchor = switchStatement;
                }
            }
        }

        return anchor;
    }

    @RequiredReadAction
    public static boolean isMethodUsage(PsiElement element) {
        if (element instanceof PsiEnumConstant) {
            return JavaLanguage.INSTANCE.equals(element.getLanguage());
        }
        if (!(element instanceof PsiJavaCodeReferenceElement)) {
            return false;
        }
        PsiElement parent = element.getParent();
        if (parent instanceof PsiCall) {
            return true;
        }
        else if (parent instanceof PsiAnonymousClass) {
            return element.equals(((PsiAnonymousClass) parent).getBaseClassReference());
        }
        return false;
    }

    @Nullable
    public static PsiExpressionList getArgumentListByMethodReference(PsiElement ref) {
        if (ref instanceof PsiEnumConstant) {
            return ((PsiEnumConstant) ref).getArgumentList();
        }
        PsiElement parent = ref.getParent();
        if (parent instanceof PsiCall) {
            return ((PsiCall) parent).getArgumentList();
        }
        else if (parent instanceof PsiAnonymousClass) {
            return ((PsiNewExpression) parent.getParent()).getArgumentList();
        }
        LOG.assertTrue(false);
        return null;
    }

    public static PsiCall getCallExpressionByMethodReference(PsiElement ref) {
        if (ref instanceof PsiEnumConstant) {
            return (PsiCall) ref;
        }
        PsiElement parent = ref.getParent();
        if (parent instanceof PsiMethodCallExpression) {
            return (PsiMethodCallExpression) parent;
        }
        else if (parent instanceof PsiNewExpression) {
            return (PsiNewExpression) parent;
        }
        else if (parent instanceof PsiAnonymousClass) {
            return (PsiNewExpression) parent.getParent();
        }
        else {
            LOG.assertTrue(false);
            return null;
        }
    }

    /**
     * @return List of highlighters
     */
    @RequiredReadAction
    public static List<RangeHighlighter> highlightAllOccurrences(Project project, PsiElement[] occurrences, Editor editor) {
        ArrayList<RangeHighlighter> highlighters = new ArrayList<>();
        HighlightManager highlightManager = HighlightManager.getInstance(project);
        if (occurrences.length > 1) {
            for (PsiElement occurrence : occurrences) {
                RangeMarker rangeMarker = occurrence.getUserData(ElementToWorkOn.TEXT_RANGE);
                if (rangeMarker != null && rangeMarker.isValid()) {
                    highlightManager
                        .addRangeHighlight(editor, rangeMarker.getStartOffset(), rangeMarker.getEndOffset(), EditorColors.SEARCH_RESULT_ATTRIBUTES, true, highlighters);
                }
                else {
                    TextRange textRange = occurrence.getTextRange();
                    highlightManager.addRangeHighlight(editor, textRange.getStartOffset(), textRange.getEndOffset(), EditorColors.SEARCH_RESULT_ATTRIBUTES, true, highlighters);
                }
            }
        }
        return highlighters;
    }

    @RequiredWriteAction
    public static String createTempVar(PsiExpression expr, PsiElement context, boolean declareFinal) throws IncorrectOperationException {
        PsiElement anchorStatement = getParentStatement(context, true);
        LOG.assertTrue(anchorStatement != null && anchorStatement.getParent() != null);

        Project project = expr.getProject();
        String[] suggestedNames =
            JavaCodeStyleManager.getInstance(project).suggestVariableName(VariableKind.LOCAL_VARIABLE, null, expr, null).names;
        String prefix = suggestedNames[0];
        String id = JavaCodeStyleManager.getInstance(project).suggestUniqueVariableName(prefix, context, true);

        PsiElementFactory factory = JavaPsiFacade.getInstance(expr.getProject()).getElementFactory();

        if (expr instanceof PsiParenthesizedExpression) {
            PsiExpression expr1 = ((PsiParenthesizedExpression) expr).getExpression();
            if (expr1 != null) {
                expr = expr1;
            }
        }
        PsiDeclarationStatement decl = factory.createVariableDeclarationStatement(id, expr.getType(), expr);
        if (declareFinal) {
            PsiUtil.setModifierProperty(((PsiLocalVariable) decl.getDeclaredElements()[0]), PsiModifier.FINAL, true);
        }
        anchorStatement.getParent().addBefore(decl, anchorStatement);

        return id;
    }

    @RequiredReadAction
    public static int verifySafeCopyExpression(PsiElement expr) {
        return verifySafeCopyExpressionSubElement(expr);
    }

    @RequiredReadAction
    private static int verifySafeCopyExpressionSubElement(PsiElement element) {
        int result = EXPR_COPY_SAFE;
        if (element == null) {
            return result;
        }

        if (element instanceof PsiThisExpression || element instanceof PsiSuperExpression || element instanceof PsiIdentifier) {
            return EXPR_COPY_SAFE;
        }

        if (element instanceof PsiMethodCallExpression) {
            result = EXPR_COPY_UNSAFE;
        }

        if (element instanceof PsiNewExpression) {
            return EXPR_COPY_PROHIBITED;
        }

        if (element instanceof PsiAssignmentExpression) {
            return EXPR_COPY_PROHIBITED;
        }

        if (isPlusPlusOrMinusMinus(element)) {
            return EXPR_COPY_PROHIBITED;
        }

        PsiElement[] children = element.getChildren();

        for (PsiElement child : children) {
            int childResult = verifySafeCopyExpressionSubElement(child);
            result = Math.max(result, childResult);
        }
        return result;
    }

    @RequiredWriteAction
    public static PsiExpression convertInitializerToNormalExpression(PsiExpression expression, PsiType forcedReturnType)
        throws IncorrectOperationException {
        if (expression instanceof PsiArrayInitializerExpression) {
            return createNewExpressionFromArrayInitializer((PsiArrayInitializerExpression) expression, forcedReturnType);
        }
        return expression;
    }

    @RequiredWriteAction
    public static PsiExpression createNewExpressionFromArrayInitializer(PsiArrayInitializerExpression initializer, PsiType forcedType)
        throws IncorrectOperationException {
        PsiType initializerType = null;
        if (initializer != null) {
            if (forcedType != null) {
                initializerType = forcedType;
            }
            else {
                initializerType = getTypeByExpression(initializer);
            }
        }
        if (initializerType == null) {
            return initializer;
        }
        LOG.assertTrue(initializerType instanceof PsiArrayType);
        PsiElementFactory factory = JavaPsiFacade.getInstance(initializer.getProject()).getElementFactory();
        PsiNewExpression result =
            (PsiNewExpression) factory.createExpressionFromText("new " + initializerType.getPresentableText() + "{}", null);
        result = (PsiNewExpression) CodeStyleManager.getInstance(initializer.getProject()).reformat(result);
        PsiArrayInitializerExpression arrayInitializer = result.getArrayInitializer();
        LOG.assertTrue(arrayInitializer != null);
        arrayInitializer.replace(initializer);
        return result;
    }

    @RequiredWriteAction
    public static void makeMethodAbstract(PsiClass targetClass, PsiMethod method) throws IncorrectOperationException {
        if (!method.hasModifierProperty(PsiModifier.DEFAULT)) {
            PsiCodeBlock body = method.getBody();
            if (body != null) {
                body.delete();
            }

            PsiUtil.setModifierProperty(method, PsiModifier.ABSTRACT, true);
        }

        prepareForInterface(method);

        if (!targetClass.isInterface()) {
            PsiUtil.setModifierProperty(targetClass, PsiModifier.ABSTRACT, true);
        }

    }

    @RequiredWriteAction
    public static void makeMethodDefault(PsiMethod method) throws IncorrectOperationException {
        PsiUtil.setModifierProperty(method, PsiModifier.DEFAULT, true);
        PsiUtil.setModifierProperty(method, PsiModifier.ABSTRACT, false);

        prepareForInterface(method);
    }

    @RequiredWriteAction
    private static void prepareForInterface(PsiMethod method) {
        PsiUtil.setModifierProperty(method, PsiModifier.FINAL, false);
        PsiUtil.setModifierProperty(method, PsiModifier.SYNCHRONIZED, false);
        PsiUtil.setModifierProperty(method, PsiModifier.NATIVE, false);
        removeFinalParameters(method);
    }

    public static boolean isInsideAnonymousOrLocal(PsiElement element, PsiElement upTo) {
        for (PsiElement current = element; current != null && current != upTo; current = current.getParent()) {
            if (current instanceof PsiAnonymousClass) {
                return true;
            }
            if (current instanceof PsiClass && current.getParent() instanceof PsiDeclarationStatement) {
                return true;
            }
        }
        return false;
    }

    public static PsiExpression unparenthesizeExpression(PsiExpression expression) {
        while (expression instanceof PsiParenthesizedExpression) {
            PsiExpression innerExpression = ((PsiParenthesizedExpression) expression).getExpression();
            if (innerExpression == null) {
                return expression;
            }
            expression = innerExpression;
        }
        return expression;
    }

    public static PsiExpression outermostParenthesizedExpression(PsiExpression expression) {
        while (expression.getParent() instanceof PsiParenthesizedExpression) {
            expression = (PsiParenthesizedExpression) expression.getParent();
        }
        return expression;
    }

    @RequiredReadAction
    public static String getNewInnerClassName(PsiClass aClass, String oldInnerClassName, String newName) {
        if (!oldInnerClassName.endsWith(aClass.getName())) {
            return newName;
        }
        StringBuilder buffer = new StringBuilder(oldInnerClassName);
        buffer.replace(buffer.length() - aClass.getName().length(), buffer.length(), newName);
        return buffer.toString();
    }

    public static void visitImplicitSuperConstructorUsages(PsiClass subClass,
                                                           ImplicitConstructorUsageVisitor implicitConstructorUsageVistor,
                                                           PsiClass superClass) {
        PsiMethod baseDefaultConstructor = findDefaultConstructor(superClass);
        PsiMethod[] constructors = subClass.getConstructors();
        if (constructors.length > 0) {
            for (PsiMethod constructor : constructors) {
                PsiStatement[] statements = constructor.getBody().getStatements();
                if (statements.length < 1 || !JavaHighlightUtil.isSuperOrThisCall(statements[0], true, true)) {
                    implicitConstructorUsageVistor.visitConstructor(constructor, baseDefaultConstructor);
                }
            }
        }
        else {
            implicitConstructorUsageVistor.visitClassWithoutConstructors(subClass);
        }
    }

    private static PsiMethod findDefaultConstructor(PsiClass aClass) {
        PsiMethod[] constructors = aClass.getConstructors();
        for (PsiMethod constructor : constructors) {
            if (constructor.getParameterList().getParametersCount() == 0) {
                return constructor;
            }
        }

        return null;
    }

    @RequiredWriteAction
    public static void renameConflictingTypeParameters(PsiMember memberCopy, PsiClass targetClass) {
        if (memberCopy instanceof PsiTypeParameterListOwner typeParameterListOwner && !memberCopy.hasModifierProperty(PsiModifier.STATIC)) {
            UniqueNameGenerator nameGenerator = new UniqueNameGenerator();
            for (PsiTypeParameter param : PsiUtil.typeParametersIterable(targetClass)) {
                String paramName = param.getName();
                if (paramName != null) {
                    nameGenerator.addExistingName(paramName);
                }
            }

            PsiSubstitutor substitutor = PsiSubstitutor.EMPTY;
            PsiElementFactory factory = JavaPsiFacade.getElementFactory(memberCopy.getProject());
            for (PsiTypeParameter parameter : typeParameterListOwner.getTypeParameters()) {
                String parameterName = parameter.getName();
                if (parameterName == null) {
                    continue;
                }
                if (!nameGenerator.test(parameterName)) {
                    substitutor = substitutor.put(parameter, PsiSubstitutor.EMPTY.substitute(
                        factory.createTypeParameter(nameGenerator.generateUniqueName(parameterName), PsiClassType.EMPTY_ARRAY)));
                }
            }
            if (!PsiSubstitutor.EMPTY.equals(substitutor)) {
                //rename usages in the method
                replaceMovedMemberTypeParameters(memberCopy, PsiUtil.typeParametersIterable(typeParameterListOwner), substitutor, factory);
                for (Map.Entry<PsiTypeParameter, PsiType> entry : substitutor.getSubstitutionMap().entrySet()) {
                    //rename declaration after all usages renamed
                    entry.getKey().setName(entry.getValue().getCanonicalText());
                }
            }
        }
    }

    @RequiredWriteAction
    public static void replaceMovedMemberTypeParameters(PsiElement member,
                                                        Iterable<PsiTypeParameter> parametersIterable,
                                                        PsiSubstitutor substitutor,
                                                        PsiElementFactory factory) {
        Map<PsiElement, PsiElement> replacement = new LinkedHashMap<>();
        for (PsiTypeParameter parameter : parametersIterable) {
            PsiType substitutedType = substitutor.substitute(parameter);
            if (substitutedType == null) {
                substitutedType = TypeConversionUtil.erasure(factory.createType(parameter));
            }
            for (PsiReference reference : ReferencesSearch.search(parameter, new LocalSearchScope(member))) {
                PsiElement element = reference.getElement();
                PsiElement parent = element.getParent();
                if (parent instanceof PsiTypeElement) {
                    replacement.put(parent, factory.createTypeElement(substitutedType));
                }
                else if (element instanceof PsiJavaCodeReferenceElement && substitutedType instanceof PsiClassType) {
                    replacement.put(element, factory.createReferenceElementByType((PsiClassType) substitutedType));
                }
            }
        }
        for (PsiElement element : replacement.keySet()) {
            if (element.isValid()) {
                element.replace(replacement.get(element));
            }
        }
    }

    @Nullable
    @RequiredReadAction
    public static PsiMethod getChainedConstructor(PsiMethod constructor) {
        PsiCodeBlock constructorBody = constructor.getBody();
        if (constructorBody == null) {
            return null;
        }
        PsiStatement[] statements = constructorBody.getStatements();
        if (statements.length == 1 && statements[0] instanceof PsiExpressionStatement) {
            PsiExpression expression = ((PsiExpressionStatement) statements[0]).getExpression();
            if (expression instanceof PsiMethodCallExpression) {
                PsiMethodCallExpression methodCallExpression = (PsiMethodCallExpression) expression;
                PsiReferenceExpression methodExpr = methodCallExpression.getMethodExpression();
                if ("this".equals(methodExpr.getReferenceName())) {
                    return (PsiMethod) methodExpr.resolve();
                }
            }
        }
        return null;
    }

    public static boolean isInMovedElement(PsiElement element, Set<PsiMember> membersToMove) {
        for (PsiMember member : membersToMove) {
            if (PsiTreeUtil.isAncestor(member, element, false)) {
                return true;
            }
        }
        return false;
    }

    @RequiredReadAction
    public static boolean inImportStatement(PsiReference ref, PsiElement element) {
        if (PsiTreeUtil.getParentOfType(element, PsiImportStatement.class) != null) {
            return true;
        }
        PsiFile containingFile = element.getContainingFile();
        if (containingFile instanceof PsiJavaFile) {
            PsiImportList importList = ((PsiJavaFile) containingFile).getImportList();
            if (importList != null) {
                TextRange refRange = ref.getRangeInElement().shiftRight(element.getTextRange().getStartOffset());
                for (PsiImportStatementBase importStatementBase : importList.getAllImportStatements()) {
                    TextRange textRange = importStatementBase.getTextRange();
                    if (textRange.contains(refRange)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @RequiredWriteAction
    public static PsiStatement putStatementInLoopBody(PsiStatement declaration, PsiElement container, PsiElement finalAnchorStatement)
        throws IncorrectOperationException {
        PsiElementFactory elementFactory = JavaPsiFacade.getInstance(container.getProject()).getElementFactory();
        if (isLoopOrIf(container)) {
            PsiStatement loopBody = getLoopBody(container, finalAnchorStatement);
            PsiStatement loopBodyCopy = loopBody != null ? (PsiStatement) loopBody.copy() : null;
            PsiBlockStatement blockStatement = (PsiBlockStatement) elementFactory
                .createStatementFromText("{}", null);
            blockStatement = (PsiBlockStatement) CodeStyleManager.getInstance(container.getProject()).reformat(blockStatement);
            PsiElement prevSibling = loopBody.getPrevSibling();
            if (prevSibling instanceof PsiWhiteSpace) {
                PsiElement pprev = prevSibling.getPrevSibling();
                if (!(pprev instanceof PsiComment) || !((PsiComment) pprev).getTokenType().equals(JavaTokenType.END_OF_LINE_COMMENT)) {
                    prevSibling.delete();
                }
            }
            blockStatement = (PsiBlockStatement) loopBody.replace(blockStatement);
            PsiCodeBlock codeBlock = blockStatement.getCodeBlock();
            declaration = (PsiStatement) codeBlock.add(declaration);
            JavaCodeStyleManager.getInstance(declaration.getProject()).shortenClassReferences(declaration);
            if (loopBodyCopy != null) {
                codeBlock.add(loopBodyCopy);
            }
        }
        else if (container instanceof PsiLambdaExpression) {
            PsiLambdaExpression lambdaExpression = (PsiLambdaExpression) container;
            PsiElement lambdaExpressionBody = lambdaExpression.getBody();
            LOG.assertTrue(lambdaExpressionBody != null);

            PsiLambdaExpression expressionFromText = (PsiLambdaExpression) elementFactory
                .createExpressionFromText(lambdaExpression.getParameterList().getText() + " -> {}", lambdaExpression);
            PsiCodeBlock newBody = (PsiCodeBlock) expressionFromText.getBody();
            LOG.assertTrue(newBody != null);
            newBody.add(declaration);

            PsiStatement lastBodyStatement;
            if (PsiType.VOID.equals(LambdaUtil.getFunctionalInterfaceReturnType(lambdaExpression))) {
                lastBodyStatement = elementFactory.createStatementFromText("a;", lambdaExpression);
                ((PsiExpressionStatement) lastBodyStatement).getExpression().replace(lambdaExpressionBody);
            }
            else {
                lastBodyStatement = elementFactory.createStatementFromText("return a;", lambdaExpression);
                PsiExpression returnValue = ((PsiReturnStatement) lastBodyStatement).getReturnValue();
                LOG.assertTrue(returnValue != null);
                returnValue.replace(lambdaExpressionBody);
            }
            newBody.add(lastBodyStatement);

            PsiLambdaExpression copy = (PsiLambdaExpression) lambdaExpression.replace(expressionFromText);
            newBody = (PsiCodeBlock) copy.getBody();
            LOG.assertTrue(newBody != null);
            declaration = newBody.getStatements()[0];
            declaration = (PsiStatement) JavaCodeStyleManager.getInstance(declaration.getProject()).shortenClassReferences(declaration);
        }
        return declaration;
    }

    @Nullable
    private static PsiStatement getLoopBody(PsiElement container, PsiElement anchorStatement) {
        if (container instanceof PsiLoopStatement) {
            return ((PsiLoopStatement) container).getBody();
        }
        else if (container instanceof PsiIfStatement) {
            PsiStatement thenBranch = ((PsiIfStatement) container).getThenBranch();
            if (thenBranch != null && PsiTreeUtil.isAncestor(thenBranch, anchorStatement, false)) {
                return thenBranch;
            }
            PsiStatement elseBranch = ((PsiIfStatement) container).getElseBranch();
            if (elseBranch != null && PsiTreeUtil.isAncestor(elseBranch, anchorStatement, false)) {
                return elseBranch;
            }
            LOG.assertTrue(false);
        }
        LOG.assertTrue(false);
        return null;
    }

    public static boolean isLoopOrIf(PsiElement element) {
        return element instanceof PsiLoopStatement || element instanceof PsiIfStatement;
    }

    public interface ImplicitConstructorUsageVisitor {
        void visitConstructor(PsiMethod constructor, PsiMethod baseConstructor);

        void visitClassWithoutConstructors(PsiClass aClass);
    }

    public interface Graph<T> {
        Set<T> getVertices();

        Set<T> getTargets(T source);
    }

    /**
     * Returns subset of <code>graph.getVertices()</code> that is a transitive closure (by <code>graph.getTargets()</code>)
     * of the following property: initialRelation.test() of vertex or <code>graph.getTargets(vertex)</code> is true.
     * <p/>
     * Note that <code>graph.getTargets()</code> is not necessarily a subset of <code>graph.getVertex()</code>
     *
     * @param graph
     * @param initialRelation
     * @return subset of graph.getVertices()
     */
    public static <T> Set<T> transitiveClosure(Graph<T> graph, Predicate<T> initialRelation) {
        Set<T> result = new HashSet<>();

        Set<T> vertices = graph.getVertices();
        boolean anyChanged;
        do {
            anyChanged = false;
            for (T currentVertex : vertices) {
                if (!result.contains(currentVertex)) {
                    if (!initialRelation.test(currentVertex)) {
                        Set<T> targets = graph.getTargets(currentVertex);
                        for (T currentTarget : targets) {
                            if (result.contains(currentTarget) || initialRelation.test(currentTarget)) {
                                result.add(currentVertex);
                                anyChanged = true;
                                break;
                            }
                        }
                    }
                    else {
                        result.add(currentVertex);
                    }
                }
            }
        }
        while (anyChanged);
        return result;
    }

    public static boolean equivalentTypes(PsiType t1, PsiType t2, PsiManager manager) {
        while (t1 instanceof PsiArrayType) {
            if (!(t2 instanceof PsiArrayType)) {
                return false;
            }
            t1 = ((PsiArrayType) t1).getComponentType();
            t2 = ((PsiArrayType) t2).getComponentType();
        }

        if (t1 instanceof PsiPrimitiveType) {
            return t2 instanceof PsiPrimitiveType && t1.equals(t2);
        }

        return manager.areElementsEquivalent(PsiUtil.resolveClassInType(t1), PsiUtil.resolveClassInType(t2));
    }

    public static List<PsiVariable> collectReferencedVariables(PsiElement scope) {
        final List<PsiVariable> result = new ArrayList<>();
        scope.accept(new JavaRecursiveElementWalkingVisitor() {
            @Override
            @RequiredReadAction
            public void visitReferenceExpression(PsiReferenceExpression expression) {
                PsiElement element = expression.resolve();
                if (element instanceof PsiVariable variable) {
                    result.add(variable);
                }
                PsiExpression qualifier = expression.getQualifierExpression();
                if (qualifier != null) {
                    qualifier.accept(this);
                }
            }
        });
        return result;
    }

    @RequiredReadAction
    public static boolean isModifiedInScope(PsiVariable variable, PsiElement scope) {
        for (PsiReference reference : ReferencesSearch.search(variable, new LocalSearchScope(scope), false)) {
            if (isAssignmentLHS(reference.getElement())) {
                return true;
            }
        }
        return false;
    }

    @RequiredReadAction
    private static String getNameOfReferencedParameter(PsiDocTag tag) {
        LOG.assertTrue("param".equals(tag.getName()));
        PsiElement[] dataElements = tag.getDataElements();
        if (dataElements.length < 1) {
            return null;
        }
        return dataElements[0].getText();
    }

    @RequiredWriteAction
    public static void fixJavadocsForParams(PsiMethod method, Set<PsiParameter> newParameters) throws IncorrectOperationException {
        fixJavadocsForParams(method, newParameters, params -> false);
    }

    @RequiredWriteAction
    public static void fixJavadocsForParams(PsiMethod method,
                                            Set<PsiParameter> newParameters,
                                            Predicate<Pair<PsiParameter, String>> eqCondition) throws IncorrectOperationException {
        PsiDocComment docComment = method.getDocComment();
        if (docComment == null) {
            return;
        }
        PsiParameter[] parameters = method.getParameterList().getParameters();
        PsiDocTag[] paramTags = docComment.findTagsByName("param");
        if (parameters.length > 0 && newParameters.size() < parameters.length && paramTags.length == 0) {
            return;
        }
        Map<PsiParameter, PsiDocTag> tagForParam = new HashMap<>();
        for (PsiParameter parameter : parameters) {
            boolean found = false;
            for (PsiDocTag paramTag : paramTags) {
                if (parameter.getName().equals(getNameOfReferencedParameter(paramTag))) {
                    tagForParam.put(parameter, paramTag);
                    found = true;
                    break;
                }
            }
            if (!found) {
                for (PsiDocTag paramTag : paramTags) {
                    String paramName = getNameOfReferencedParameter(paramTag);
                    if (eqCondition.test(Pair.create(parameter, paramName))) {
                        tagForParam.put(parameter, paramTag);
                        found = true;
                        break;
                    }
                }
            }
            if (!found && !newParameters.contains(parameter)) {
                tagForParam.put(parameter, null);
            }
        }

        List<PsiDocTag> newTags = new ArrayList<>();
        for (PsiParameter parameter : parameters) {
            if (tagForParam.containsKey(parameter)) {
                PsiDocTag psiDocTag = tagForParam.get(parameter);
                if (psiDocTag != null) {
                    PsiDocTag copy = (PsiDocTag) psiDocTag.copy();
                    PsiDocTagValue valueElement = copy.getValueElement();
                    if (valueElement != null) {
                        valueElement.replace(createParamTag(parameter).getValueElement());
                    }
                    newTags.add(copy);
                }
            }
            else {
                newTags.add(createParamTag(parameter));
            }
        }
        PsiElement anchor = paramTags.length > 0 ? paramTags[0].getPrevSibling() : null;
        for (PsiDocTag paramTag : paramTags) {
            paramTag.delete();
        }
        for (PsiDocTag psiDocTag : newTags) {
            anchor = anchor != null && anchor.isValid() ? docComment.addAfter(psiDocTag, anchor) : docComment.add(psiDocTag);
        }
    }

    private static PsiDocTag createParamTag(PsiParameter parameter) {
        return JavaPsiFacade.getInstance(parameter.getProject()).getElementFactory().createParamTag(parameter.getName(), "");
    }

    @RequiredWriteAction
    public static PsiDirectory createPackageDirectoryInSourceRoot(PackageWrapper aPackage, VirtualFile sourceRoot)
        throws IncorrectOperationException {
        PsiDirectory[] directories = aPackage.getDirectories();
        for (PsiDirectory directory : directories) {
            if (VirtualFileUtil.isAncestor(sourceRoot, directory.getVirtualFile(), false)) {
                return directory;
            }
        }
        String qNameToCreate = qNameToCreateInSourceRoot(aPackage, sourceRoot);
        String[] shortNames = qNameToCreate.split("\\.");
        PsiDirectory current = aPackage.getManager().findDirectory(sourceRoot);
        LOG.assertTrue(current != null);
        for (String shortName : shortNames) {
            PsiDirectory subdirectory = current.findSubdirectory(shortName);
            if (subdirectory == null) {
                subdirectory = current.createSubdirectory(shortName);
            }
            current = subdirectory;
        }
        return current;
    }

    public static String qNameToCreateInSourceRoot(PackageWrapper aPackage, VirtualFile sourceRoot) throws IncorrectOperationException {
        String targetQName = aPackage.getQualifiedName();
        String sourceRootPackage =
            ProjectRootManager.getInstance(aPackage.getManager().getProject()).getFileIndex().getPackageNameByDirectory(sourceRoot);
        if (!canCreateInSourceRoot(sourceRootPackage, targetQName)) {
            throw new IncorrectOperationException(
                "Cannot create package '" + targetQName + "' in source folder " + sourceRoot.getPresentableUrl());
        }
        String result = targetQName.substring(sourceRootPackage.length());
        if (StringUtil.startsWithChar(result, '.')) {
            result = result.substring(1);  // remove initial '.'
        }
        return result;
    }

    public static boolean canCreateInSourceRoot(String sourceRootPackage, String targetQName) {
        if (sourceRootPackage == null || !targetQName.startsWith(sourceRootPackage)) {
            return false;
        }
        return sourceRootPackage.length() == 0
            || targetQName.length() == sourceRootPackage.length()
            || targetQName.charAt(sourceRootPackage.length()) == '.';
    }


    @Nullable
    @RequiredReadAction
    public static PsiDirectory findPackageDirectoryInSourceRoot(PackageWrapper aPackage, VirtualFile sourceRoot) {
        PsiDirectory[] directories = aPackage.getDirectories();
        for (PsiDirectory directory : directories) {
            if (VirtualFileUtil.isAncestor(sourceRoot, directory.getVirtualFile(), false)) {
                return directory;
            }
        }
        String qNameToCreate;
        try {
            qNameToCreate = qNameToCreateInSourceRoot(aPackage, sourceRoot);
        }
        catch (IncorrectOperationException e) {
            return null;
        }
        String[] shortNames = qNameToCreate.split("\\.");
        PsiDirectory current = aPackage.getManager().findDirectory(sourceRoot);
        LOG.assertTrue(current != null);
        for (String shortName : shortNames) {
            PsiDirectory subdirectory = current.findSubdirectory(shortName);
            if (subdirectory == null) {
                return null;
            }
            current = subdirectory;
        }
        return current;
    }

    public static class ConditionCache<T> implements Predicate<T> {
        private final Predicate<T> myCondition;
        private final HashSet<T> myProcessedSet = new HashSet<>();
        private final HashSet<T> myTrueSet = new HashSet<>();

        public ConditionCache(Predicate<T> condition) {
            myCondition = condition;
        }

        @Override
        public boolean test(T object) {
            if (!myProcessedSet.contains(object)) {
                myProcessedSet.add(object);
                boolean value = myCondition.test(object);
                if (value) {
                    myTrueSet.add(object);
                    return true;
                }
                return false;
            }
            return myTrueSet.contains(object);
        }
    }

    public static class IsDescendantOf implements Predicate<PsiClass> {
        private final PsiClass myClass;
        private final ConditionCache<PsiClass> myConditionCache;

        public IsDescendantOf(PsiClass aClass) {
            myClass = aClass;
            myConditionCache = new ConditionCache<>(thisClass -> InheritanceUtil.isInheritorOrSelf(thisClass, myClass, true));
        }

        @Override
        public boolean test(PsiClass aClass) {
            return myConditionCache.test(aClass);
        }
    }

    @Nullable
    @RequiredWriteAction
    public static PsiTypeParameterList createTypeParameterListWithUsedTypeParameters(PsiElement... elements) {
        return createTypeParameterListWithUsedTypeParameters(null, elements);
    }

    @Nullable
    @RequiredWriteAction
    public static PsiTypeParameterList createTypeParameterListWithUsedTypeParameters(@Nullable PsiTypeParameterList fromList,
                                                                                     PsiElement... elements) {
        return createTypeParameterListWithUsedTypeParameters(fromList, typeParam -> true, elements);
    }

    @Nullable
    @RequiredWriteAction
    public static PsiTypeParameterList createTypeParameterListWithUsedTypeParameters(@Nullable PsiTypeParameterList fromList,
                                                                                     Predicate<PsiTypeParameter> filter,
                                                                                     PsiElement... elements) {
        if (elements.length == 0) {
            return null;
        }
        Set<PsiTypeParameter> used = new HashSet<>();
        for (PsiElement element : elements) {
            if (element == null) {
                continue;
            }
            collectTypeParameters(used, element, filter);  //pull up extends cls class with type params

        }

        if (fromList != null) {
            used.retainAll(Arrays.asList(fromList.getTypeParameters()));
        }

        PsiTypeParameter[] typeParameters = used.toArray(new PsiTypeParameter[used.size()]);

        Arrays.sort(typeParameters, Comparator.comparingInt(tp -> tp.getTextRange().getStartOffset()));

        PsiElementFactory elementFactory = JavaPsiFacade.getInstance(elements[0].getProject()).getElementFactory();
        try {
            PsiClass aClass = elementFactory.createClassFromText("class A {}", null);
            PsiTypeParameterList list = aClass.getTypeParameterList();
            assert list != null;
            for (PsiTypeParameter typeParameter : typeParameters) {
                list.add(typeParameter);
            }
            return list;
        }
        catch (IncorrectOperationException e) {
            LOG.error(e);
            assert false;
            return null;
        }
    }

    public static void collectTypeParameters(Set<PsiTypeParameter> used, PsiElement element) {
        collectTypeParameters(used, element, typeParam -> true);
    }

    public static void collectTypeParameters(final Set<PsiTypeParameter> used, final PsiElement element,
                                             final Predicate<PsiTypeParameter> filter) {
        element.accept(new JavaRecursiveElementVisitor() {
            @Override
            @RequiredReadAction
            public void visitReferenceElement(PsiJavaCodeReferenceElement reference) {
                super.visitReferenceElement(reference);
                if (!reference.isQualified()
                    && reference.resolve() instanceof PsiTypeParameter typeParameter
                    && PsiTreeUtil.isAncestor(typeParameter.getOwner(), element, false)
                    && filter.test(typeParameter)) {
                    used.add(typeParameter);
                }
            }

            @Override
            public void visitExpression(PsiExpression expression) {
                super.visitExpression(expression);
                PsiType type = expression.getType();
                if (type != null) {
                    TypeParameterSearcher searcher = new TypeParameterSearcher();
                    type.accept(searcher);
                    for (PsiTypeParameter typeParam : searcher.myTypeParams) {
                        if (PsiTreeUtil.isAncestor(typeParam.getOwner(), element, false) && filter.test(typeParam)) {
                            used.add(typeParam);
                        }
                    }
                }
            }

            class TypeParameterSearcher extends PsiTypeVisitor<Boolean> {
                private final Set<PsiTypeParameter> myTypeParams = new HashSet<>();

                @Override
                public Boolean visitType(PsiType type) {
                    return false;
                }

                @Override
                public Boolean visitArrayType(PsiArrayType arrayType) {
                    return arrayType.getComponentType().accept(this);
                }

                @Override
                public Boolean visitClassType(PsiClassType classType) {
                    PsiClass aClass = classType.resolve();
                    if (aClass instanceof PsiTypeParameter) {
                        myTypeParams.add((PsiTypeParameter) aClass);
                    }

                    PsiType[] types = classType.getParameters();
                    for (PsiType psiType : types) {
                        psiType.accept(this);
                    }
                    return false;
                }

                @Override
                public Boolean visitWildcardType(PsiWildcardType wildcardType) {
                    PsiType bound = wildcardType.getBound();
                    if (bound != null) {
                        bound.accept(this);
                    }
                    return false;
                }
            }
        });
    }

    @RequiredWriteAction
    public static PsiCodeBlock expandExpressionLambdaToCodeBlock(PsiLambdaExpression lambdaExpression) {
        PsiElement body = lambdaExpression.getBody();
        if (!(body instanceof PsiExpression)) {
            return (PsiCodeBlock) body;
        }

        String newLambdaText = "{";
        if (!PsiType.VOID.equals(LambdaUtil.getFunctionalInterfaceReturnType(lambdaExpression))) {
            newLambdaText += "return ";
        }
        newLambdaText += "a;}";

        Project project = lambdaExpression.getProject();
        PsiCodeBlock codeBlock = JavaPsiFacade.getElementFactory(project).createCodeBlockFromText(newLambdaText, lambdaExpression);
        PsiStatement statement = codeBlock.getStatements()[0];
        if (statement instanceof PsiReturnStatement) {
            PsiExpression value = ((PsiReturnStatement) statement).getReturnValue();
            LOG.assertTrue(value != null);
            value.replace(body);
        }
        else if (statement instanceof PsiExpressionStatement) {
            ((PsiExpressionStatement) statement).getExpression().replace(body);
        }
        PsiElement arrow = PsiTreeUtil.skipWhitespacesBackward(body);
        if (arrow != null && arrow.getNextSibling() != body) {
            lambdaExpression.deleteChildRange(arrow.getNextSibling(), body.getPrevSibling());
        }
        return (PsiCodeBlock) CodeStyleManager.getInstance(project).reformat(body.replace(codeBlock));
    }
}
