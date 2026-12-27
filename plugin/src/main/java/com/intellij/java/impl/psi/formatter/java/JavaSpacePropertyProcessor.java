// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.java.impl.psi.formatter.java;

import com.intellij.java.impl.psi.codeStyle.JavaCodeStyle;
import com.intellij.java.impl.psi.impl.source.codeStyle.ImportHelper;
import com.intellij.java.impl.psi.impl.source.tree.StdTokenSets;
import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.LanguageLevel;
import com.intellij.java.language.impl.lexer.JavaLexer;
import com.intellij.java.language.impl.parser.ExpressionParser;
import com.intellij.java.language.impl.psi.impl.source.javadoc.PsiDocMethodOrFieldRef;
import com.intellij.java.language.impl.psi.impl.source.tree.ChildRole;
import com.intellij.java.language.impl.psi.impl.source.tree.ElementType;
import com.intellij.java.language.impl.psi.impl.source.tree.JavaDocElementType;
import com.intellij.java.language.impl.psi.impl.source.tree.JavaElementType;
import com.intellij.java.language.impl.psi.impl.source.tree.java.EnumConstantElement;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.javadoc.*;
import com.intellij.java.language.psi.tree.java.IJavaElementType;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.document.util.TextRange;
import consulo.language.ast.*;
import consulo.language.codeStyle.*;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.impl.ast.CompositeElement;
import consulo.language.impl.ast.TreeUtil;
import consulo.language.impl.psi.SourceTreeToPsiMap;
import consulo.language.lexer.Lexer;
import consulo.language.psi.*;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.logging.Logger;
import consulo.util.lang.Pair;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import static consulo.language.codeStyle.CommonCodeStyleSettings.*;
import static consulo.util.lang.Pair.pair;

public final class JavaSpacePropertyProcessor extends JavaElementVisitor {
    private static final Logger LOG = Logger.getInstance(JavaSpacePropertyProcessor.class);

    private static final TokenSet REF_LIST_KEYWORDS = TokenSet.create(
        JavaTokenType.EXTENDS_KEYWORD, JavaTokenType.IMPLEMENTS_KEYWORD,
        JavaTokenType.THROWS_KEYWORD, JavaTokenType.PERMITS_KEYWORD, JavaTokenType.WITH_KEYWORD
    );

    private static final TokenSet ESCAPED_TOKENS = TokenSet.create(
        JavaTokenType.LT, JavaTokenType.LTLT, JavaTokenType.LTLTEQ,
        JavaTokenType.GT, JavaTokenType.GTGT, JavaTokenType.GTGTEQ, JavaTokenType.GTGTGTEQ,
        JavaTokenType.AND, JavaTokenType.ANDAND, JavaTokenType.ANDEQ,
        JavaTokenType.STRING_LITERAL
    );

    private static final Map<Pair<IElementType, IElementType>, Boolean> ourTokenStickingMatrix = new ConcurrentHashMap<>();

    private Spacing myResult;
    private PsiElement myParent;
    private int myRole1;
    private int myRole2;
    private ASTNode myChild1;
    private ASTNode myChild2;
    private IElementType myType1;
    private IElementType myType2;
    private CommonCodeStyleSettings mySettings;
    private CodeStyleValues myJavaSettings;
    private ImportHelper myImportHelper;

    @RequiredReadAction
    private JavaSpacePropertyProcessor(Block block, CommonCodeStyleSettings settings, CodeStyleValues javaSettings) {
        ASTNode child = AbstractJavaBlock.getTreeNode(block);
        if (child == null || isErrorElement(child)) {
            myResult = Spacing.getReadOnlySpacing();
            return;
        }

        init(child);
        mySettings = settings;
        myJavaSettings = javaSettings;

        if (myChild1 == null) {
            // Given node corresponds to the first document block.
            if (FormatterUtil.isFormatterCalledExplicitly()) {
                createSpaceInCode(false);
            }
            return;
        }

        PsiElement myChild1Psi1 = myChild1.getPsi();
        PsiElement myChild1Psi2 = myChild2.getPsi();
        if (myChild1Psi1 == null || myChild1Psi1.getLanguage() != JavaLanguage.INSTANCE
            || myChild1Psi2 == null || myChild1Psi2.getLanguage() != JavaLanguage.INSTANCE) {
            return;
        }

        if (block instanceof TextLineBlock) {
            myResult = ((TextLineBlock) block).spacing();
            return;
        }
        if (block instanceof CStyleCommentBlock) {
            myResult = ((CStyleCommentBlock) block).getSpacing();
            return;
        }

        if (myChild2 != null && StdTokenSets.COMMENT_BIT_SET.contains(myType2)) {
            if (mySettings.KEEP_FIRST_COLUMN_COMMENT) {
                myResult = Spacing.createKeepingFirstColumnSpacing(0, Integer.MAX_VALUE, true, mySettings.KEEP_BLANK_LINES_IN_CODE);
            }
            else {
                myResult = Spacing.createSpacing(0, Integer.MAX_VALUE, 0, true, mySettings.KEEP_BLANK_LINES_IN_CODE);
            }
        }
        else if (myParent != null) {
            myParent.accept(this);

            if (myResult == null) {
                ASTNode prev = getPrevElementType(myChild2);
                if (prev != null && prev.getElementType() == JavaTokenType.END_OF_LINE_COMMENT) {
                    myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
                }
                else if (!canStickChildrenTogether(myChild1, myChild2)) {
                    myResult =
                        Spacing.createSpacing(1, Integer.MIN_VALUE, 0, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
                }
                else if (myType1 == JavaTokenType.C_STYLE_COMMENT) {
                    myResult = null;
                }
                else if (!shouldKeepSpace(myParent)) {
                    myResult = Spacing.createSpacing(0, 0, 0, true, mySettings.KEEP_BLANK_LINES_IN_CODE);
                }
            }
        }
    }

    private static boolean isErrorElement(ASTNode child) {
        return child != null && child.getPsi() instanceof PsiErrorElement;
    }

    private static boolean shouldKeepSpace(PsiElement parent) {
        ASTNode node = parent.getNode();
        if (node == null) {
            return true;
        }

        IElementType type = node.getElementType();
        if (type == JavaDocElementType.DOC_TAG_VALUE_ELEMENT) {
            return PsiTreeUtil.getParentOfType(parent, PsiDocMethodOrFieldRef.class) != null;
        }

        return type == JavaDocElementType.DOC_COMMENT || type == JavaDocElementType.DOC_TAG || type == JavaDocElementType.DOC_INLINE_TAG;
    }

    private void init(ASTNode child) {
        if (child == null) {
            return;
        }
        ASTNode treePrev = child.getTreePrev();
        while (treePrev != null && FormatterUtil.containsWhiteSpacesOnly(treePrev)) {
            treePrev = treePrev.getTreePrev();
        }
        if (treePrev == null) {
            init(child.getTreeParent());
        }
        else {
            myChild2 = child;
            myChild1 = treePrev;
            CompositeElement parent = (CompositeElement) treePrev.getTreeParent();
            myParent = SourceTreeToPsiMap.treeElementToPsi(parent);
            myRole1 = parent.getChildRole(treePrev);
            myType1 = treePrev.getElementType();
            myRole2 = parent.getChildRole(child);
            myType2 = child.getElementType();
        }
    }

    @Override
    public void visitArrayAccessExpression(PsiArrayAccessExpression expression) {
        if (myRole1 == ChildRole.ARRAY && myRole2 == ChildRole.LBRACKET) {
            createSpaceInCode(false);
        }
        else if (myRole1 == ChildRole.LBRACKET || myRole2 == ChildRole.RBRACKET) {
            createSpaceInCode(mySettings.SPACE_WITHIN_BRACKETS);
        }
    }

    private void createSpaceInCode(boolean space) {
        createSpaceProperty(space, mySettings.KEEP_BLANK_LINES_IN_CODE);
    }

    @Override
    public void visitNewExpression(PsiNewExpression expression) {
        if (myRole2 == ChildRole.ARRAY_INITIALIZER) {
            createSpaceInCode(mySettings.SPACE_BEFORE_ARRAY_INITIALIZER_LBRACE);
        }
        else if (myRole1 == ChildRole.NEW_KEYWORD) {
            createSpaceInCode(true);
        }
        else if (myRole2 == ChildRole.ARGUMENT_LIST) {
            createSpaceInCode(mySettings.SPACE_BEFORE_METHOD_CALL_PARENTHESES);
        }
        // We don't want to insert space between brackets in case of expression like 'new int[] {1}', hence, we check that exactly
        // one of the children is bracket.
        else if (myRole1 == ChildRole.LBRACKET ^ myRole2 == ChildRole.RBRACKET) {
            createSpaceInCode(mySettings.SPACE_WITHIN_BRACKETS);
        }
    }

    @Override
    @RequiredReadAction
    public void visitArrayInitializerExpression(PsiArrayInitializerExpression expression) {
        visitArrayInitializer();
    }

    @Override
    @RequiredReadAction
    public void visitClass(PsiClass aClass) {
        if (myType1 == JavaDocElementType.DOC_COMMENT) {
            myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS);
            return;
        }
        if (myRole2 == ChildRole.LBRACE) {
            myResult = getSpaceBeforeClassLBrace(aClass);
        }
        else if (myRole1 == ChildRole.LBRACE || isEndOfLineCommentAfterLBrace(myChild1)) {
            if (aClass.isEnum()) {
                createSpacingForEnumBraces(true);
            }
            else if (myRole2 == ChildRole.RBRACE && mySettings.KEEP_SIMPLE_CLASSES_IN_ONE_LINE) {
                int spaces = mySettings.SPACE_WITHIN_BRACES ? 1 : 0;
                myResult =
                    Spacing.createSpacing(spaces, spaces, 0, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS);
            }
            else if (aClass instanceof PsiAnonymousClass) {
                if (myRole2 == ChildRole.CLASS_INITIALIZER && isTheOnlyClassMember(myChild2)) {
                    myResult = Spacing.createSpacing(0, 0, 0,
                        mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS
                    );
                }
                else {
                    myResult = Spacing.createSpacing(0, 0, mySettings.BLANK_LINES_AFTER_ANONYMOUS_CLASS_HEADER + 1,
                        mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS
                    );
                }
            }
            else {
                myResult = Spacing.createSpacing(1, 1, mySettings.BLANK_LINES_AFTER_CLASS_HEADER + 1,
                    mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS
                );
            }
        }
        else if (myRole2 == ChildRole.RBRACE && aClass.isEnum()) {
            createSpacingForEnumBraces(false);
        }
        else if (myRole1 == ChildRole.COMMA && aClass.isEnum() && isJavadocHoldingEnumConstant(myChild2)) {
            createParenthSpace(true, true);
        }
        else if (aClass instanceof PsiAnonymousClass && ElementType.JAVA_PLAIN_COMMENT_BIT_SET.contains(myType1)) {
            ASTNode prev = myChild1.getTreePrev();
            if (prev.getElementType() == TokenType.WHITE_SPACE && !StringUtil.containsLineBreak(prev.getChars())) {
                prev = prev.getTreePrev();
            }
            if (prev.getElementType() == JavaTokenType.LBRACE) {
                myResult = Spacing.createSpacing(0, 0, mySettings.BLANK_LINES_AFTER_ANONYMOUS_CLASS_HEADER + 1,
                    mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS
                );
            }
            else {
                processClassBody();
            }
        }
        else if (myChild1.getElementType() == JavaTokenType.COMMA && myType2 == JavaTokenType.SEMICOLON && aClass.isEnum()) {
            createParenthSpace(true, false);
        }
        else if (aClass instanceof PsiAnonymousClass && myRole2 == ChildRole.ARGUMENT_LIST) {
            createSpaceInCode(mySettings.SPACE_BEFORE_METHOD_CALL_PARENTHESES);
        }
        else {
            processClassBody();
        }
    }

    @RequiredReadAction
    private void createSpacingForEnumBraces(boolean isLbrace) {
        ASTNode node = myParent.getNode().findChildByType(JavaTokenType.LBRACE);
        int startOffset;
        if (node == null) {
            startOffset = myParent.getTextOffset();
        }
        else {
            startOffset = node.getTextRange().getStartOffset();
        }
        int spaces = myJavaSettings.get(JavaCodeStyle.SPACE_INSIDE_ONE_LINE_ENUM_BRACES) ? 1 : 0;
        TextRange textRange = new TextRange(startOffset, myParent.getTextRange().getEndOffset());
        int blankLinesCount = isLbrace ? mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS : mySettings.KEEP_BLANK_LINES_BEFORE_RBRACE;
        myResult = Spacing.createDependentLFSpacing(spaces, spaces, textRange, mySettings.KEEP_LINE_BREAKS, blankLinesCount);
    }

    private static boolean isJavadocHoldingEnumConstant(ASTNode node) {
        if (!(node instanceof EnumConstantElement)) {
            return false;
        }
        return node.getFirstChildNode() instanceof PsiDocComment;
    }

    @RequiredReadAction
    private Spacing getSpaceBeforeMethodLBrace(PsiMethod method) {
        int space = mySettings.SPACE_BEFORE_METHOD_LBRACE ? 1 : 0;
        int methodBraceStyle = mySettings.METHOD_BRACE_STYLE;

        if (methodBraceStyle == END_OF_LINE) {
            return createNonLFSpace(space, null);
        }
        else if (methodBraceStyle == NEXT_LINE_IF_WRAPPED) {
            TextRange headerRange = new TextRange(getMethodHeaderStartOffset(method), getMethodHeaderEndOffset(method));
            return createNonLFSpace(space, headerRange);
        }
        else if (shouldHandleAsSimpleMethod(method)) {
            TextRange rangeWithoutAnnotations = new TextRange(getMethodHeaderStartOffset(method), method.getTextRange().getEndOffset());
            return createNonLFSpace(space, rangeWithoutAnnotations);
        }

        return Spacing.createSpacing(space, space, 1, false, mySettings.KEEP_BLANK_LINES_IN_CODE);
    }

    @RequiredReadAction
    private static int getMethodHeaderEndOffset(PsiMethod method) {
        PsiElement headerEnd = method.getBody() != null ? method.getBody().getPrevSibling() : null;
        if (headerEnd != null) {
            return headerEnd.getTextRange().getEndOffset();
        }
        return method.getTextRange().getEndOffset();
    }

    @RequiredReadAction
    private Spacing getSpaceBeforeClassLBrace(PsiClass aClass) {
        int space = mySettings.SPACE_BEFORE_CLASS_LBRACE ? 1 : 0;
        int classBraceStyle = mySettings.CLASS_BRACE_STYLE;

        if (classBraceStyle == END_OF_LINE || shouldHandleAsSimpleClass(aClass)) {
            return createNonLFSpace(space, null);
        }
        else if (classBraceStyle == NEXT_LINE_IF_WRAPPED) {
            PsiIdentifier nameIdentifier = aClass.getNameIdentifier();
            int startOffset =
                nameIdentifier == null ? myParent.getTextRange().getStartOffset() : nameIdentifier.getTextRange().getStartOffset();
            TextRange range = new TextRange(startOffset, myChild1.getTextRange().getEndOffset());
            return createNonLFSpace(space, range);
        }

        return Spacing.createSpacing(space, space, 1, false, mySettings.KEEP_BLANK_LINES_IN_CODE);
    }

    @RequiredReadAction
    private Spacing getSpaceBeforeLBrace(
        ASTNode lBraceBlock,
        boolean spaceBeforeLbrace,
        @Nullable TextRange nextLineIfWrappedOptionRange
    ) {
        int space = spaceBeforeLbrace ? 1 : 0;

        if (mySettings.BRACE_STYLE == END_OF_LINE) {
            return createNonLFSpace(space, null);
        }
        else if (mySettings.BRACE_STYLE == NEXT_LINE_IF_WRAPPED) {
            return createNonLFSpace(space, nextLineIfWrappedOptionRange);
        }
        else if (shouldHandleAsSimpleBlock(lBraceBlock)) {
            return createNonLFSpace(space, lBraceBlock.getTextRange());
        }

        return Spacing.createSpacing(space, space, 1, false, mySettings.KEEP_BLANK_LINES_IN_CODE);
    }

    @RequiredReadAction
    private boolean shouldHandleAsSimpleClass(PsiClass aClass) {
        if (!mySettings.KEEP_SIMPLE_CLASSES_IN_ONE_LINE) {
            return false;
        }

        PsiElement lBrace = aClass.getLBrace();
        PsiElement rBrace = aClass.getRBrace();
        if (lBrace != null && rBrace != null) {
            if (lBrace.getPrevSibling() instanceof PsiWhiteSpace beforeLBrace && beforeLBrace.textContains('\n')) {
                return false;
            }

            PsiElement betweenBraces = lBrace.getNextSibling();
            if (betweenBraces == rBrace || isWhiteSpaceWithoutLineFeeds(betweenBraces) && betweenBraces.getNextSibling() == rBrace) {
                return true;
            }
        }

        return false;
    }

    @RequiredReadAction
    private static boolean isWhiteSpaceWithoutLineFeeds(@Nullable PsiElement betweenBraces) {
        return betweenBraces instanceof PsiWhiteSpace && !betweenBraces.textContains('\n');
    }

    @RequiredReadAction
    private boolean shouldHandleAsSimpleBlock(ASTNode node) {
        if (!mySettings.KEEP_SIMPLE_BLOCKS_IN_ONE_LINE) {
            return false;
        }

        if (node.getPsi().getPrevSibling() instanceof PsiWhiteSpace prev && prev.textContains('\n')) {
            return false;
        }
        return !node.textContains('\n');
    }

    @RequiredReadAction
    private boolean shouldHandleAsSimpleMethod(PsiMethod method) {
        if (!mySettings.KEEP_SIMPLE_METHODS_IN_ONE_LINE) {
            return false;
        }
        PsiCodeBlock body = method.getBody();
        return body != null && !body.textContains('\n')
            && (!myJavaSettings.get(JavaCodeStyle.NEW_LINE_WHEN_BODY_IS_PRESENTED) || body.isEmpty());
    }

    @RequiredReadAction
    private static int getMethodHeaderStartOffset(PsiMethod method) {
        PsiTypeParameterList typeParameterList = PsiTreeUtil.findChildOfType(method, PsiTypeParameterList.class);
        if (typeParameterList != null) {
            PsiElement nextNonWsElem = PsiTreeUtil.skipWhitespacesForward(typeParameterList);
            if (nextNonWsElem != null) {
                return nextNonWsElem.getTextRange().getStartOffset();
            }
        }
        return method.getTextRange().getStartOffset();
    }

    @RequiredReadAction
    private static boolean isEndOfLineCommentAfterLBrace(ASTNode node) {
        if (node.getPsi() instanceof PsiComment) {
            PsiElement ws = node.getPsi().getPrevSibling();
            if (isWhiteSpaceWithoutLineFeeds(ws)) {
                PsiElement beforeWs = ws.getPrevSibling();
                if (PsiUtil.isJavaToken(beforeWs, JavaTokenType.LBRACE)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isTheOnlyClassMember(ASTNode node) {
        ASTNode next = node.getTreeNext();
        if (next == null || !(next.getElementType() == JavaTokenType.RBRACE)) {
            return false;
        }

        ASTNode prev = node.getTreePrev();
        if (prev == null || !(prev.getElementType() == JavaTokenType.LBRACE)) {
            return false;
        }

        return true;
    }

    @RequiredReadAction
    private void processClassBody() {
    /*if (myChild1 instanceof JspJavaComment || myChild2 instanceof JspJavaComment) {
      myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, 0);
    }
    else*/
        if (processMethod()) {
            /* do nothing */
        }
        else if (myRole2 == ChildRole.CLASS_INITIALIZER) {
            if (myRole1 == ChildRole.LBRACE) {
                myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
            }
            else if (myRole1 == ChildRole.FIELD) {
                int blankLines = myJavaSettings.get(JavaCodeStyle.BLANK_LINES_AROUND_INITIALIZER) + 1;
                myResult = Spacing.createSpacing(0, mySettings.SPACE_BEFORE_CLASS_LBRACE ? 1 : 0, blankLines, mySettings.KEEP_LINE_BREAKS,
                    mySettings.KEEP_BLANK_LINES_BEFORE_RBRACE
                );
            }
            else if (myRole1 == ChildRole.CLASS) {
                setAroundClassSpacing();
            }
            else {
                int blankLines = getLinesAroundMethod() + 1;
                myResult =
                    Spacing.createSpacing(0, 0, blankLines, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS);
            }
        }
        else if (myRole1 == ChildRole.CLASS_INITIALIZER) {
            if (myRole2 == ChildRole.RBRACE) {
                int minLineFeeds = getMinLineFeedsBetweenRBraces(myChild1);
                myResult =
                    Spacing.createSpacing(
                        0,
                        Integer.MAX_VALUE,
                        minLineFeeds,
                        mySettings.KEEP_LINE_BREAKS,
                        mySettings.KEEP_BLANK_LINES_BEFORE_RBRACE
                    );
            }
            else if (myRole2 == ChildRole.CLASS) {
                setAroundClassSpacing();
            }
            else {
                int blankLines = myJavaSettings.get(JavaCodeStyle.BLANK_LINES_AROUND_INITIALIZER) + 1;
                myResult =
                    Spacing.createSpacing(
                        0,
                        Integer.MAX_VALUE,
                        blankLines,
                        mySettings.KEEP_LINE_BREAKS,
                        mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS
                    );
            }
        }
        else if (myRole1 == ChildRole.CLASS) {
            if (myRole2 == ChildRole.RBRACE) {
                myResult = Spacing.createSpacing(0, Integer.MAX_VALUE, getLineBreaksBeforeClassEnd(), mySettings.KEEP_LINE_BREAKS,
                    mySettings.KEEP_BLANK_LINES_BEFORE_RBRACE
                );
            }
            else {
                int blankLines = mySettings.BLANK_LINES_AROUND_CLASS + 1;
                myResult =
                    Spacing.createSpacing(
                        0,
                        Integer.MAX_VALUE,
                        blankLines,
                        mySettings.KEEP_LINE_BREAKS,
                        mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS
                    );
            }
        }
        else if (myRole2 == ChildRole.CLASS) {
            if (myRole1 == ChildRole.LBRACE) {
                myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, 0);
            }
            else {
                int blankLines = mySettings.BLANK_LINES_AROUND_CLASS + 1;
                myResult =
                    Spacing.createSpacing(
                        0,
                        Integer.MAX_VALUE,
                        blankLines,
                        mySettings.KEEP_LINE_BREAKS,
                        mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS
                    );
            }
        }

        else if (myRole2 == ChildRole.FIELD) {
            if (myRole1 == ChildRole.COMMA) {
                createSpaceProperty(true, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
            }
            else if (myRole1 == ChildRole.LBRACE) {
                myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, 0);
            }
            else {
                int blankLines = getLinesAroundField() + 1;
                myResult =
                    Spacing.createSpacing(
                        0,
                        Integer.MAX_VALUE,
                        blankLines,
                        mySettings.KEEP_LINE_BREAKS,
                        mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS
                    );
            }
        }

        else if (myRole1 == ChildRole.FIELD) {
            if (myRole2 == ChildRole.COMMA) {
                ASTNode lastChildNode = myChild1.getLastChildNode();
                if (lastChildNode != null && lastChildNode.getElementType() == JavaTokenType.SEMICOLON) {
                    myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS);
                }
                else {
                    createSpaceProperty(false, false, 0);
                }
            }
            else if (myRole2 == ChildRole.RBRACE) {
                myResult = Spacing.createSpacing(0, Integer.MAX_VALUE,
                    getLineBreaksBeforeClassEnd(),
                    mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_BEFORE_RBRACE
                );
            }
            else {
                int blankLines = getLinesAroundField() + 1;
                myResult =
                    Spacing.createSpacing(
                        0,
                        Integer.MAX_VALUE,
                        blankLines,
                        mySettings.KEEP_LINE_BREAKS,
                        mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS
                    );
            }
        }
        else if (myRole2 == ChildRole.COMMA || myType2 == JavaTokenType.SEMICOLON) {
            createSpaceProperty(false, false, 0);
        }
        else if (myRole1 == ChildRole.COMMA) {
            createSpaceProperty(mySettings.SPACE_AFTER_COMMA, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS);
        }

        else if (myRole1 == ChildRole.MODIFIER_LIST) {
            processModifierList();
        }

        else if (myRole1 == ChildRole.LBRACE && myRole2 == ChildRole.RBRACE) {
            myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_BEFORE_RBRACE);
        }

        else if (myRole2 == ChildRole.EXTENDS_LIST || myRole2 == ChildRole.IMPLEMENTS_LIST || myRole2 == ChildRole.PERMITS_LIST) {
            createSpaceInCode(true);
        }

        else if (myRole2 == ChildRole.TYPE_PARAMETER_LIST) {
            createSpaceInCode(myJavaSettings.get(JavaCodeStyle.SPACE_BEFORE_OPENING_ANGLE_BRACKET_IN_TYPE_PARAMETER));
        }

        else if (myRole2 == ChildRole.ARGUMENT_LIST) {
            createSpaceInCode(false);
        }
        else if (myRole2 == ChildRole.RBRACE) {
            myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_BEFORE_RBRACE);
        }
    }

    private int getLineBreaksBeforeClassEnd() {
        return myParent instanceof PsiAnonymousClass ? 1 : mySettings.BLANK_LINES_BEFORE_CLASS_END + 1;
    }

    /**
     * Initializes {@link #myResult} property with {@link Spacing} which {@code 'min line feeds'} property is defined
     * from {@link CommonCodeStyleSettings#BLANK_LINES_AROUND_CLASS} value.
     */
    private void setAroundClassSpacing() {
        myResult = Spacing.createSpacing(0, Integer.MAX_VALUE, mySettings.BLANK_LINES_AROUND_CLASS + 1,
            mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS
        );
    }

    @RequiredReadAction
    private boolean processMethod() {
        if (myRole2 == ChildRole.METHOD || myType2 == JavaElementType.METHOD) {
            if (myRole1 == ChildRole.LBRACE) {
                myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, 0);
            }
            else if (myRole1 == ChildRole.CLASS_INITIALIZER) {
                int blankLines = myJavaSettings.get(JavaCodeStyle.BLANK_LINES_AROUND_INITIALIZER) + 1;
                myResult =
                    Spacing.createSpacing(
                        0,
                        Integer.MAX_VALUE,
                        blankLines,
                        mySettings.KEEP_LINE_BREAKS,
                        mySettings.KEEP_BLANK_LINES_BEFORE_RBRACE
                    );
            }
            else {
                int blankLines = getLinesAroundMethod() + 1;
                myResult =
                    Spacing.createSpacing(0, 0, blankLines, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS);
            }
        }
        else if (myRole1 == ChildRole.METHOD || myType1 == JavaElementType.METHOD) {
            if (myRole1 == ChildRole.LBRACE) {
                myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, 0);
            }
            else {
                int blankLines = getLinesAroundMethod() + 1;
                myResult =
                    Spacing.createSpacing(0, 0, blankLines, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS);
            }
            if (myRole2 == ChildRole.RBRACE) {
                myResult = Spacing.createSpacing(0, Integer.MAX_VALUE, getLineBreaksBeforeClassEnd(),
                    mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_BEFORE_RBRACE
                );
            }
            else {
                int blankLines = getLinesAroundMethod() + 1;
                myResult =
                    Spacing.createSpacing(
                        0,
                        Integer.MAX_VALUE,
                        blankLines,
                        mySettings.KEEP_LINE_BREAKS,
                        mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS
                    );
            }
        }
        return myResult != null;
    }

    /**
     * Allows to calculate {@code 'min line feed'} setting of the {@link Spacing} to be used between two closing braces
     * (assuming that left AST node that ends with closing brace is given to this method).
     *
     * @param leftNode left AST node that ends with closing brace
     * @return {@code 'min line feed'} setting of {@link Spacing} object to use for the given AST node and
     * closing brace
     */
    private static int getMinLineFeedsBetweenRBraces(ASTNode leftNode) {
        // The general idea is to return zero in situation when opening curly braces goes one after other, e.g.
        //     new Expectations() {{
        //         foo();}}
        // We don't want line feed between closing curly braces here.

        if (leftNode == null || leftNode.getElementType() != JavaElementType.CLASS_INITIALIZER) {
            return 1;
        }

        ASTNode lbraceCandidate = leftNode.getTreePrev();
        return lbraceCandidate != null && lbraceCandidate.getElementType() == JavaTokenType.LBRACE ? 0 : 1;
    }

    @RequiredReadAction
    private int getLinesAroundMethod() {
        boolean useInterfaceMethodSpacing = !isClass(myParent) || isAbstractMethod(myChild1) && isAbstractMethod(myChild2);
        return useInterfaceMethodSpacing ? mySettings.BLANK_LINES_AROUND_METHOD_IN_INTERFACE : mySettings.BLANK_LINES_AROUND_METHOD;
    }

    private int getLinesAroundField() {
        if (isClass(myParent)) {
            return JavaFormatterAnnotationUtil.isFieldWithAnnotations(myChild2)
                ? myJavaSettings.get(JavaCodeStyle.BLANK_LINES_AROUND_FIELD_WITH_ANNOTATIONS)
                : mySettings.BLANK_LINES_AROUND_FIELD;
        }
        else {
            return mySettings.BLANK_LINES_AROUND_FIELD_IN_INTERFACE;
        }
    }

    private static boolean isClass(PsiElement parent) {
        return parent instanceof PsiClass psiClass && !psiClass.isInterface();
    }

    @RequiredReadAction
    private static boolean isAbstractMethod(ASTNode node) {
        return node.getPsi() instanceof PsiMethod method && method.isAbstract();
    }

    @Override
    public void visitInstanceOfExpression(PsiInstanceOfExpression expression) {
        createSpaceInCode(true);
    }

    @Override
    @RequiredReadAction
    public void visitEnumConstantInitializer(PsiEnumConstantInitializer enumConstantInitializer) {
        if (myRole2 == ChildRole.EXTENDS_LIST || myRole2 == ChildRole.IMPLEMENTS_LIST || myRole2 == ChildRole.PERMITS_LIST) {
            createSpaceInCode(true);
        }
        else {
            processMethod();
        }
    }

    @Override
    public void visitPatternVariable(PsiPatternVariable variable) {
        super.visitPatternVariable(variable);
        if (myType1 == JavaElementType.TYPE && myType2 == JavaTokenType.IDENTIFIER) {
            createSpaceInCode(true);
        }
    }

    @Override
    public void visitImportList(PsiImportList list) {
        if (ElementType.IMPORT_STATEMENT_BASE_BIT_SET.contains(myType1) &&
            ElementType.IMPORT_STATEMENT_BASE_BIT_SET.contains(myType2)) {
            if (myImportHelper == null) {
                myImportHelper = new ImportHelper(myJavaSettings);
            }
            int emptyLines = myImportHelper.getEmptyLinesBetween(
                SourceTreeToPsiMap.treeToPsiNotNull(myChild1),
                SourceTreeToPsiMap.treeToPsiNotNull(myChild2)
            ) + 1;
            // the layout alone tells how many lines are between two imports
            int keepBlankLines =
                myJavaSettings.get(JavaCodeStyle.KEEP_BLANK_LINES_BETWEEN_IMPORTS) ? mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS : 0;
            myResult = Spacing.createSpacing(0, 0, emptyLines, mySettings.KEEP_LINE_BREAKS, keepBlankLines);
        }
    }

    @Override
    public void visitFile(PsiFile file) {
        if (myType1 == JavaElementType.PACKAGE_STATEMENT) {
            int lf = mySettings.BLANK_LINES_AFTER_PACKAGE + 1;
            myResult = Spacing.createSpacing(0, 0, lf, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS);
        }

        else if (myType2 == JavaElementType.PACKAGE_STATEMENT) {
            int lf = mySettings.BLANK_LINES_BEFORE_PACKAGE + 1;
            // special case when header before package
            int keepLines = myType1 == JavaTokenType.C_STYLE_COMMENT
                ? myJavaSettings.get(JavaCodeStyle.KEEP_BLANK_LINES_BETWEEN_PACKAGE_DECLARATION_AND_HEADER)
                : mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS;
            myResult = Spacing.createSpacing(0, 0, lf, mySettings.KEEP_LINE_BREAKS, keepLines);
        }

        else if (myType1 == JavaElementType.IMPORT_LIST) {
            int lf = mySettings.BLANK_LINES_AFTER_IMPORTS + 1;
            myResult = Spacing.createSpacing(0, 0, lf, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS);
        }

        else if (myType2 == JavaElementType.IMPORT_LIST) {
            int lf = mySettings.BLANK_LINES_BEFORE_IMPORTS + 1;
            myResult = Spacing.createSpacing(0, 0, lf, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS);
        }
        else if (myType2 == JavaElementType.CLASS) {
            int lf = mySettings.BLANK_LINES_AROUND_CLASS + 1;
            myResult = Spacing.createSpacing(0, 0, lf, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS);
        }
    }

    @Override
    @RequiredReadAction
    public void visitWhileStatement(PsiWhileStatement statement) {
        if (myRole2 == ChildRole.LPARENTH) {
            createSpaceInCode(mySettings.SPACE_BEFORE_WHILE_PARENTHESES);
        }
        else if (myRole1 == ChildRole.LPARENTH || myRole2 == ChildRole.RPARENTH) {
            createSpaceInCode(mySettings.SPACE_WITHIN_WHILE_PARENTHESES);
        }
        else if (myRole2 == ChildRole.LOOP_BODY || myType2 == JavaElementType.CODE_BLOCK) {
            if (myType2 == JavaElementType.BLOCK_STATEMENT) {
                myResult = getSpaceBeforeLBrace(myChild2, mySettings.SPACE_BEFORE_WHILE_LBRACE, null);
            }
            else {
                createSpacingBeforeElementInsideControlStatement();
            }
        }
    }

    @Override
    @RequiredReadAction
    public void visitDoWhileStatement(PsiDoWhileStatement statement) {
        if (myRole1 == ChildRole.WHILE_KEYWORD && myRole2 == ChildRole.LPARENTH) {
            createSpaceInCode(mySettings.SPACE_BEFORE_WHILE_PARENTHESES);
        }
        else if (myRole1 == ChildRole.LPARENTH || myRole2 == ChildRole.RPARENTH) {
            createSpaceInCode(mySettings.SPACE_WITHIN_WHILE_PARENTHESES);
        }
        else if (myRole2 == ChildRole.LOOP_BODY) {
            if (myType2 == JavaElementType.BLOCK_STATEMENT) {
                myResult = getSpaceBeforeLBrace(myChild2, mySettings.SPACE_BEFORE_DO_LBRACE, null);
            }
            else {
                createSpacingBeforeElementInsideControlStatement();
            }
        }
        else if (myRole1 == ChildRole.LOOP_BODY || myType2 == JavaElementType.CODE_BLOCK) {
            processOnNewLineCondition(mySettings.WHILE_ON_NEW_LINE, mySettings.SPACE_BEFORE_WHILE_KEYWORD);
        }
    }

    @RequiredReadAction
    private void processOnNewLineCondition(boolean onNewLine, boolean createSpaceInline) {
        if (onNewLine) {
            if (!mySettings.KEEP_SIMPLE_BLOCKS_IN_ONE_LINE) {
                myResult = Spacing.createSpacing(1, 1, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
            }
            else {
                myResult = Spacing.createDependentLFSpacing(
                    0,
                    1,
                    myParent.getTextRange(),
                    mySettings.KEEP_LINE_BREAKS,
                    mySettings.KEEP_BLANK_LINES_IN_CODE
                );
            }
        }
        else {
            createSpaceProperty(createSpaceInline, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
        }
    }

    @Override
    public void visitThrowStatement(PsiThrowStatement statement) {
        if (myType1 == JavaTokenType.THROW_KEYWORD) {
            createSpaceInCode(true);
        }
    }

    @Override
    @RequiredReadAction
    public void visitTryStatement(PsiTryStatement statement) {
        if (myRole2 == ChildRole.FINALLY_KEYWORD || myRole2 == ChildRole.CATCH_SECTION) {
            boolean putRightChildOnNewLine =
                myRole2 == ChildRole.FINALLY_KEYWORD ? mySettings.FINALLY_ON_NEW_LINE : mySettings.CATCH_ON_NEW_LINE;
            if (putRightChildOnNewLine) {
                processOnNewLineCondition(true, true);
            }
            else {
                boolean useSpace = myRole2 == ChildRole.CATCH_SECTION && mySettings.SPACE_BEFORE_CATCH_KEYWORD
                    || myRole2 == ChildRole.FINALLY_KEYWORD && mySettings.SPACE_BEFORE_FINALLY_KEYWORD;
                createSpaceProperty(useSpace, false, 0);
            }
            return;
        }

        if (myRole2 == ChildRole.TRY_BLOCK) {
            TextRange dependentRange = null;
            if (myChild1 instanceof PsiResourceList && mySettings.BRACE_STYLE == NEXT_LINE_IF_WRAPPED) {
                dependentRange = myChild1.getTextRange();
            }
            myResult = getSpaceBeforeLBrace(myChild2, mySettings.SPACE_BEFORE_TRY_LBRACE, dependentRange);
        }
        else if (myRole2 == ChildRole.FINALLY_BLOCK) {
            myResult = getSpaceBeforeLBrace(myChild2, mySettings.SPACE_BEFORE_FINALLY_LBRACE, null);
        }
        else if (myType2 == JavaElementType.RESOURCE_LIST) {
            createSpaceInCode(mySettings.SPACE_BEFORE_TRY_PARENTHESES);
        }
    }

    @Override
    @RequiredReadAction
    public void visitForeachStatement(PsiForeachStatement statement) {
        handleForeach();
    }

    @Override
    @RequiredReadAction
    public void visitForeachPatternStatement(PsiForeachPatternStatement statement) {
        handleForeach();
    }

    @RequiredReadAction
    private void handleForeach() {
        if (myRole1 == ChildRole.FOR_KEYWORD && myRole2 == ChildRole.LPARENTH) {
            createSpaceInCode(mySettings.SPACE_BEFORE_FOR_PARENTHESES);
        }
        else if (myRole1 == ChildRole.LPARENTH || myRole2 == ChildRole.RPARENTH) {
            createSpaceInCode(mySettings.SPACE_WITHIN_FOR_PARENTHESES);
        }
        else if (((myRole1 == ChildRole.FOR_ITERATION_PARAMETER || ElementType.JAVA_PATTERN_BIT_SET.contains(myType1)) &&
            myRole2 == ChildRole.COLON
            && myJavaSettings.get(JavaCodeStyle.SPACE_BEFORE_COLON_IN_FOREACH)) ||
            myRole1 == ChildRole.COLON && myRole2 == ChildRole.FOR_ITERATED_VALUE) {
            createSpaceInCode(true);
        }
        else if (myRole2 == ChildRole.LOOP_BODY) {
            processLoopBody();
        }
    }

    @Override
    public void visitAssignmentExpression(PsiAssignmentExpression expression) {
        if (myRole1 == ChildRole.OPERATION_SIGN || myRole2 == ChildRole.OPERATION_SIGN) {
            createSpaceInCode(mySettings.SPACE_AROUND_ASSIGNMENT_OPERATORS);
        }
    }

    @Override
    public void visitBreakStatement(PsiBreakStatement statement) {
        if (myType1 == JavaTokenType.BREAK_KEYWORD && myType2 == JavaTokenType.IDENTIFIER) {
            createSpaceProperty(true, false, 0);
        }
    }

    @Override
    public void visitYieldStatement(PsiYieldStatement statement) {
        if (myType1 == JavaTokenType.YIELD_KEYWORD && ElementType.EXPRESSION_BIT_SET.contains(myType2)) {
            createSpaceProperty(true, false, 0);
        }
    }

    @Override
    public void visitContinueStatement(PsiContinueStatement statement) {
        if (myType1 == JavaTokenType.CONTINUE_KEYWORD && myType2 == JavaTokenType.IDENTIFIER) {
            createSpaceProperty(true, false, 0);
        }
    }

    @Override
    @RequiredReadAction
    public void visitParenthesizedExpression(PsiParenthesizedExpression expression) {
        if (myRole1 == ChildRole.LPARENTH) {
            createParenthSpace(mySettings.PARENTHESES_EXPRESSION_LPAREN_WRAP, mySettings.SPACE_WITHIN_PARENTHESES);
        }
        else if (myRole2 == ChildRole.RPARENTH) {
            createParenthSpace(mySettings.PARENTHESES_EXPRESSION_RPAREN_WRAP, mySettings.SPACE_WITHIN_PARENTHESES);
        }
    }

    @Override
    @RequiredReadAction
    public void visitCodeBlock(PsiCodeBlock block) {
        processCodeBlock(keepInOneLine(block), block.getTextRange());
    }

    @Override
    public void visitCodeFragment(JavaCodeFragment codeFragment) {
        if (myChild1.getPsi() instanceof PsiStatement && myChild2.getPsi() instanceof PsiStatement) {
            myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
        }
    }

    @RequiredReadAction
    private void processCodeBlock(boolean keepInOneLine, TextRange textRange) {
        boolean lhsStatement = myChild1.getPsi() instanceof PsiStatement;
        boolean rhsStatement = myChild2.getPsi() instanceof PsiStatement;

        /*if (myParent instanceof JspCodeBlock) {
            myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
        }
        else*/
        if (myRole1 == ChildRoleBase.NONE && !lhsStatement || myRole2 == ChildRoleBase.NONE && !rhsStatement) {
            IElementType firstElementType = myType1;
            if (
                firstElementType == JavaTokenType.END_OF_LINE_COMMENT
                    ||
                    firstElementType == JavaTokenType.C_STYLE_COMMENT) {
                myResult = Spacing.createDependentLFSpacing(0, 1, myParent.getTextRange(),
                    mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE
                );
            }
            else {
                myResult = null;
            }
        }
        else if (myRole1 == ChildRole.LBRACE) {
            boolean spaceWithBody = myJavaSettings.get(JavaCodeStyle.SPACES_INSIDE_BLOCK_BRACES_WHEN_BODY_IS_PRESENT);
            int spacesAfterLBrace = mySettings.SPACE_WITHIN_BRACES || spaceWithBody && myRole2 != ChildRole.RBRACE ? 1 : 0;
            if (!keepInOneLine) {
                int blankLines = 1;
                if (myParent != null) {
                    ASTNode parentNode = myParent.getNode();
                    if (parentNode != null) {
                        ASTNode grandPa = parentNode.getTreeParent();
                        if (grandPa != null && grandPa.getElementType() == JavaElementType.METHOD) {
                            blankLines += mySettings.BLANK_LINES_BEFORE_METHOD_BODY;
                        }
                    }
                }
                myResult = Spacing.createSpacing(
                    spacesAfterLBrace, spacesAfterLBrace, blankLines, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
            }
            else {
                myResult = Spacing.createDependentLFSpacing(
                    spacesAfterLBrace, spacesAfterLBrace, textRange, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
            }
        }
        else if (myRole2 == ChildRole.RBRACE) {
            boolean spaceWithBody = myJavaSettings.get(JavaCodeStyle.SPACES_INSIDE_BLOCK_BRACES_WHEN_BODY_IS_PRESENT);
            int spacesBeforeRBrace = mySettings.SPACE_WITHIN_BRACES || spaceWithBody ? 1 : 0;
            if (!keepInOneLine) {
                myResult = Spacing.createSpacing(
                    spacesBeforeRBrace, spacesBeforeRBrace, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_BEFORE_RBRACE);
            }
            else {
                myResult = Spacing.createDependentLFSpacing(
                    spacesBeforeRBrace,
                    spacesBeforeRBrace,
                    textRange,
                    mySettings.KEEP_LINE_BREAKS,
                    mySettings.KEEP_BLANK_LINES_BEFORE_RBRACE
                );
            }
        }
        else if (myType1 == JavaElementType.SWITCH_LABEL_STATEMENT ||
            myType2 == JavaElementType.SWITCH_LABEL_STATEMENT) {
            if (myType2 == JavaElementType.BLOCK_STATEMENT) {
                myResult = getSpaceBeforeLBrace(myChild2, mySettings.SPACE_BEFORE_SWITCH_LBRACE, null);
            }
            else {
                int lineFeeds = myType1 != JavaElementType.SWITCH_LABEL_STATEMENT || mySettings.CASE_STATEMENT_ON_NEW_LINE ? 1 : 0;
                myResult = Spacing.createSpacing(1, 1, lineFeeds, true, mySettings.KEEP_BLANK_LINES_IN_CODE);
            }
        }
        else if (lhsStatement && rhsStatement) {
            int minSpaces = 0;
            int minLineFeeds = 1;
            PsiElement psi = myChild1.getPsi();

            // We want to avoid situations like below:
            //   1. Call 'introduce variable' refactoring for the code like 'System.out.println(1);';
            //   2. When KEEP_MULTIPLE_EXPRESSIONS_IN_ONE_LINE is on, the output looks like 'int i = 1; System.out.println(i);';
            // That's why we process the option only during the explicit reformat (directly invoked by an user).
            if ((mySettings.KEEP_MULTIPLE_EXPRESSIONS_IN_ONE_LINE &&
                (FormatterUtil.isFormatterCalledExplicitly() || Application.get().isUnitTestMode())) ||
                psi != null && PsiTreeUtil.hasErrorElements(psi)) {
                minSpaces = 1;
                minLineFeeds = 0;
                if (myChild1 != null) {
                    ASTNode lastElement = myChild1;
                    while (lastElement.getLastChildNode() != null) lastElement = lastElement.getLastChildNode();
                    //Not to place second statement on the same line with first one, if last ends with single line comment
                    if (lastElement instanceof PsiComment && lastElement.getElementType() == JavaTokenType.END_OF_LINE_COMMENT) {
                        minLineFeeds = 1;
                    }
                }
            }
            myResult = Spacing.createSpacing(minSpaces, 0, minLineFeeds, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
        }
    }

    @RequiredReadAction
    private boolean keepInOneLine(PsiCodeBlock block) {
        if (block.getParent() instanceof PsiMethod method) {
            return shouldHandleAsSimpleMethod(method);
        }
        else if (block.getParent() instanceof PsiLambdaExpression lambda) {
            return shouldHandleAsSimpleLambda(lambda);
        }
        else {
            return shouldHandleAsSimpleBlock(block.getNode());
        }
    }

    @RequiredReadAction
    private boolean shouldHandleAsSimpleLambda(PsiLambdaExpression lambda) {
        return mySettings.KEEP_SIMPLE_LAMBDAS_IN_ONE_LINE && !lambda.textContains('\n');
    }

    @Override
    @RequiredReadAction
    public void visitIfStatement(PsiIfStatement statement) {
        if (myRole2 == ChildRole.ELSE_KEYWORD) {
            if (myType1 != JavaElementType.BLOCK_STATEMENT) {
                myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
            }
            else if (mySettings.ELSE_ON_NEW_LINE) {
                myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
            }
            else {
                createSpaceProperty(mySettings.SPACE_BEFORE_ELSE_KEYWORD, false, 0);
            }
        }
        else if (myRole1 == ChildRole.ELSE_KEYWORD) {
            if (myType2 == JavaElementType.IF_STATEMENT) {
                if (mySettings.SPECIAL_ELSE_IF_TREATMENT) {
                    createSpaceProperty(false, false, 0);
                }
                else {
                    myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
                }
            }
            else if (myType2 == JavaElementType.BLOCK_STATEMENT || myType2 == JavaElementType.CODE_BLOCK) {
                myResult = getSpaceBeforeLBrace(myChild2, mySettings.SPACE_BEFORE_ELSE_LBRACE, null);
            }
            else {
                createSpacingBeforeElementInsideControlStatement();
            }
        }
        else if (myType2 == JavaElementType.BLOCK_STATEMENT || myType2 == JavaElementType.CODE_BLOCK) {
            boolean space = myRole2 == ChildRole.ELSE_BRANCH ? mySettings.SPACE_BEFORE_ELSE_LBRACE : mySettings.SPACE_BEFORE_IF_LBRACE;
            TextRange dependentRange = null;
            if (myRole2 == ChildRole.THEN_BRANCH) {
                PsiExpression condition = statement.getCondition();
                if (condition != null) {
                    dependentRange = condition.getTextRange();
                }
            }
            myResult = getSpaceBeforeLBrace(myChild2, space, dependentRange);
        }
        else if (myRole2 == ChildRole.LPARENTH) {
            createSpaceInCode(mySettings.SPACE_BEFORE_IF_PARENTHESES);
        }
        else if (myRole1 == ChildRole.LPARENTH || myRole2 == ChildRole.RPARENTH) {
            createSpaceInCode(mySettings.SPACE_WITHIN_IF_PARENTHESES);
        }
        else if (myRole2 == ChildRole.THEN_BRANCH) {
            createSpacingBeforeElementInsideControlStatement();
        }
    }

    private void createSpacingBeforeElementInsideControlStatement() {
        if (mySettings.KEEP_CONTROL_STATEMENT_IN_ONE_LINE && myType1 != JavaTokenType.END_OF_LINE_COMMENT) {
            createSpaceProperty(true, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
        }
        else {
            myResult = Spacing.createSpacing(1, 1, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
        }
    }

    private Spacing createNonLFSpace(int spaces, @Nullable TextRange dependantRange) {
        ASTNode prev = getPrevElementType(myChild2);
        if (prev != null && prev.getElementType() == JavaTokenType.END_OF_LINE_COMMENT) {
            return Spacing.createSpacing(0, Integer.MAX_VALUE, 1, false, mySettings.KEEP_BLANK_LINES_IN_CODE);
        }
        else if (dependantRange != null) {
            return Spacing.createDependentLFSpacing(spaces, spaces, dependantRange, false, mySettings.KEEP_BLANK_LINES_IN_CODE);
        }
        else {
            return Spacing.createSpacing(spaces, spaces, 0, false, 0);
        }
    }

    private static
    @Nullable
    ASTNode getPrevElementType(ASTNode child) {
        return FormatterUtil.getPreviousNonWhitespaceLeaf(child);
    }

    @Override
    public void visitPolyadicExpression(PsiPolyadicExpression expression) {
        if (myRole1 == ChildRole.OPERATION_SIGN || myRole2 == ChildRole.OPERATION_SIGN) {
            IElementType i = expression.getOperationTokenType();
            if (i == JavaTokenType.OROR || i == JavaTokenType.ANDAND) {
                createSpaceInCode(mySettings.SPACE_AROUND_LOGICAL_OPERATORS);
            }
            else if (i == JavaTokenType.OR || i == JavaTokenType.AND || i == JavaTokenType.XOR) {
                createSpaceInCode(mySettings.SPACE_AROUND_BITWISE_OPERATORS);
            }
            else if (i == JavaTokenType.EQEQ || i == JavaTokenType.NE) {
                createSpaceInCode(mySettings.SPACE_AROUND_EQUALITY_OPERATORS);
            }
            else if (i == JavaTokenType.GT || i == JavaTokenType.LT || i == JavaTokenType.GE || i == JavaTokenType.LE) {
                createSpaceInCode(mySettings.SPACE_AROUND_RELATIONAL_OPERATORS);
            }
            else if (ExpressionParser.ADDITIVE_OPS.contains(i)) {
                createSpaceInCode(mySettings.SPACE_AROUND_ADDITIVE_OPERATORS);
            }
            else if (ExpressionParser.MULTIPLICATIVE_OPS.contains(i)) {
                createSpaceInCode(mySettings.SPACE_AROUND_MULTIPLICATIVE_OPERATORS);
            }
            else if (ExpressionParser.SHIFT_OPS.contains(i)) {
                createSpaceInCode(mySettings.SPACE_AROUND_SHIFT_OPERATORS);
            }
            else {
                createSpaceInCode(false);
            }
        }
    }

    @Override
    public void visitField(PsiField field) {
        if (myType1 == JavaDocElementType.DOC_COMMENT) {
            myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS);
            return;
        }

        if (myRole1 == ChildRole.INITIALIZER_EQ || myRole2 == ChildRole.INITIALIZER_EQ) {
            createSpaceInCode(mySettings.SPACE_AROUND_ASSIGNMENT_OPERATORS);
        }
        else if (myRole1 == ChildRole.TYPE || myRole2 == ChildRole.TYPE) {
            createSpaceInCode(true);
        }
        else if (myType2 == JavaTokenType.SEMICOLON && isAllowedToMoveSemicolonInLongCallChain()) {
            myResult = Spacing.createDependentLFSpacing(
                0,
                0,
                myChild1.getTextRange(),
                mySettings.KEEP_LINE_BREAKS,
                mySettings.KEEP_BLANK_LINES_IN_CODE
            );
        }
        else if (myType2 == JavaTokenType.SEMICOLON) {
            createSpaceProperty(false, false, 0);
        }
        else if (myRole1 == ChildRole.MODIFIER_LIST) {
            createSpaceProperty(true, false, 0);
        }
    }

    @Override
    public void visitLocalVariable(PsiLocalVariable variable) {
        if (myRole1 == ChildRole.INITIALIZER_EQ || myRole2 == ChildRole.INITIALIZER_EQ) {
            createSpaceInCode(mySettings.SPACE_AROUND_ASSIGNMENT_OPERATORS);
        }
        else if (isFinalKeywordBefore(myChild2) && myType2 == JavaElementType.TYPE) {
            myResult = Spacing.createSpacing(1, 1, 0, false, mySettings.KEEP_BLANK_LINES_IN_CODE);
        }
        else if (myRole1 == ChildRole.MODIFIER_LIST
            || myRole2 == ChildRole.TYPE_REFERENCE
            || myRole1 == ChildRole.TYPE_REFERENCE
            || myRole2 == ChildRole.TYPE
            || myRole1 == ChildRole.TYPE) {
            createSpaceInCode(true);
        }
        else if (myType2 == JavaTokenType.SEMICOLON &&
            isAllowedToMoveSemicolonInLongCallChain()) {
            myResult = Spacing.createDependentLFSpacing(
                0,
                0,
                myChild1.getTextRange(),
                mySettings.KEEP_LINE_BREAKS,
                mySettings.KEEP_BLANK_LINES_IN_CODE
            );
        }
        else if (myType2 == JavaTokenType.SEMICOLON) {
            PsiElement pp = myParent.getParent();
            if (pp instanceof PsiDeclarationStatement) {
                PsiElement ppp = pp.getParent();
                if (ppp instanceof PsiForStatement) {
                    createSpaceInCode(mySettings.SPACE_BEFORE_SEMICOLON);
                    return;
                }
            }
            createSpaceProperty(false, false, 0);
        }
    }

    private boolean isInsidePsiForStatement() {
        return myParent.getParent() instanceof PsiDeclarationStatement decl && decl.getParent() instanceof PsiForStatement;
    }

    private static boolean isFinalKeywordBefore(ASTNode node) {
        ASTNode prevLeaf = TreeUtil.prevLeaf(node);
        if (prevLeaf != null && prevLeaf.getElementType() == TokenType.WHITE_SPACE) {
            prevLeaf = TreeUtil.prevLeaf(prevLeaf);
        }
        return prevLeaf != null && prevLeaf.getElementType() == JavaTokenType.FINAL_KEYWORD;
    }

    @Override
    @RequiredReadAction
    public void visitMethod(PsiMethod method) {
        if (myType1 == JavaDocElementType.DOC_COMMENT) {
            myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS);
            return;
        }

        if (myRole2 == ChildRole.PARAMETER_LIST) {
            createSpaceInCode(mySettings.SPACE_BEFORE_METHOD_PARENTHESES);
        }
        else if (myRole1 == ChildRole.PARAMETER_LIST && myRole2 == ChildRole.THROWS_LIST || myRole1 == ChildRole.TYPE_PARAMETER_LIST) {
            createSpaceInCode(true);
        }
        else if (myRole2 == ChildRole.METHOD_BODY) {
            myResult = getSpaceBeforeMethodLBrace(method);
        }
        else if (myRole1 == ChildRole.MODIFIER_LIST) {
            processModifierList();
        }
        else if (StdTokenSets.COMMENT_BIT_SET.contains(myType1)
            && (myRole2 == ChildRole.MODIFIER_LIST || myRole2 == ChildRole.TYPE_REFERENCE)) {
            myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, 0);
        }
        else if (myRole2 == ChildRole.DEFAULT_KEYWORD || myRole2 == ChildRole.ANNOTATION_DEFAULT_VALUE) {
            createSpaceInCode(true);
        }
        else if (myType2 == JavaTokenType.SEMICOLON) {
            createSpaceInCode(false);
        }
        else if (myRole1 == ChildRole.TYPE) {
            createSpaceInCode(true);
        }
    }

    private void processModifierList() {
        if (mySettings.MODIFIER_LIST_WRAP) {
            myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
        }
        else if (myRole1 == ChildRole.MODIFIER_LIST && myRole2 == ChildRole.PACKAGE_KEYWORD) {
            myResult = Spacing.createSpacing(1, 1, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
        }
        else if (myRole2 == ChildRole.TYPE
            && myChild1.getLastChildNode() != null
            && myChild1.getLastChildNode().getElementType() == JavaElementType.ANNOTATION
            || myRole1 == ChildRole.MODIFIER_LIST && myRole2 == ChildRole.RBRACE
            || myRole1 == ChildRole.MODIFIER_LIST && myRole2 == ChildRole.CLASS_OR_INTERFACE_KEYWORD) {
            createSpaceProperty(true, mySettings.KEEP_LINE_BREAKS, 0);
        }
        else {
            createSpaceProperty(true, false, 0);
        }
    }

    @Override
    public void visitModifierList(PsiModifierList list) {
        if (myType1 == JavaElementType.ANNOTATION && myType2 == JavaTokenType.FINAL_KEYWORD) {
            myResult = Spacing.createSpacing(1, 1, 0, false, mySettings.KEEP_BLANK_LINES_IN_CODE);
        }
        else if (myType1 == JavaTokenType.END_OF_LINE_COMMENT) {
            myResult = Spacing.createSpacing(0, Integer.MAX_VALUE, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
        }
        else {
            myResult = Spacing.createSpacing(1, 1, 0, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
        }
    }

    @Override
    @RequiredReadAction
    public void visitParameterList(PsiParameterList list) {
        if (myRole1 == ChildRole.LPARENTH && myRole2 == ChildRole.RPARENTH) {
            createParenthSpace(mySettings.METHOD_PARAMETERS_LPAREN_ON_NEXT_LINE, mySettings.SPACE_WITHIN_EMPTY_METHOD_PARENTHESES);
        }
        else if (myRole2 == ChildRole.RPARENTH) {
            createParenthSpace(mySettings.METHOD_PARAMETERS_RPAREN_ON_NEXT_LINE, mySettings.SPACE_WITHIN_METHOD_PARENTHESES);
        }
        else if (myRole2 == ChildRole.COMMA) {
            createSpaceInCode(mySettings.SPACE_BEFORE_COMMA);
        }
        else if (myRole1 == ChildRole.LPARENTH) {
            createParenthSpace(mySettings.METHOD_PARAMETERS_LPAREN_ON_NEXT_LINE, mySettings.SPACE_WITHIN_METHOD_PARENTHESES);
        }
        else if (myRole1 == ChildRole.COMMA) {
            createSpaceInCode(mySettings.SPACE_AFTER_COMMA);
        }
    }

    @Override
    @RequiredReadAction
    public void visitRecordHeader(PsiRecordHeader recordHeader) {
        if (myType2 == JavaTokenType.RPARENTH) {
            createParenthSpace(myJavaSettings.get(JavaCodeStyle.RPAREN_ON_NEW_LINE_IN_RECORD_HEADER), myJavaSettings.get(JavaCodeStyle.SPACE_WITHIN_RECORD_HEADER));
        }
        else if (myType1 == JavaTokenType.LPARENTH) {
            createParenthSpace(myJavaSettings.get(JavaCodeStyle.NEW_LINE_AFTER_LPAREN_IN_RECORD_HEADER), myJavaSettings.get(JavaCodeStyle.SPACE_WITHIN_RECORD_HEADER));
        }
        else if (myType1 == JavaTokenType.COMMA) {
            int blankLines = myJavaSettings.get(JavaCodeStyle.BLANK_LINES_BETWEEN_RECORD_COMPONENTS);
            createSpaceProperty(
                mySettings.SPACE_AFTER_COMMA,
                mySettings.KEEP_LINE_BREAKS,
                blankLines == 0 ? 0 : blankLines + 1,
                mySettings.KEEP_BLANK_LINES_IN_DECLARATIONS
            );
        }
        else if (myType2 == JavaTokenType.COMMA) {
            createSpaceInCode(mySettings.SPACE_BEFORE_COMMA);
        }
    }

    @Override
    @RequiredReadAction
    public void visitDeconstructionList(PsiDeconstructionList deconstructionList) {
        super.visitDeconstructionList(deconstructionList);
        if (myType2 == JavaTokenType.RPARENTH) {
            createParenthSpace(
                myJavaSettings.get(JavaCodeStyle.RPAREN_ON_NEW_LINE_IN_DECONSTRUCTION_PATTERN),
                myJavaSettings.get(JavaCodeStyle.SPACE_WITHIN_DECONSTRUCTION_LIST)
            );
        }
        else if (myType1 == JavaTokenType.LPARENTH) {
            createParenthSpace(
                myJavaSettings.get(JavaCodeStyle.NEW_LINE_AFTER_LPAREN_IN_DECONSTRUCTION_PATTERN),
                myJavaSettings.get(JavaCodeStyle.SPACE_WITHIN_DECONSTRUCTION_LIST)
            );
        }
        else if (myType1 == JavaTokenType.COMMA) {
            createSpaceInCode(mySettings.SPACE_AFTER_COMMA);
        }
        else if (myType2 == JavaTokenType.COMMA) {
            createSpaceInCode(mySettings.SPACE_BEFORE_COMMA);
        }
    }

    @RequiredReadAction
    private void createParenthSpace(boolean onNewLine, boolean space) {
        createParenthSpace(onNewLine, space, myParent.getTextRange());
    }

    private void createParenthSpace(boolean onNewLine, boolean space, TextRange dependence) {
        if (onNewLine) {
            int spaces = space ? 1 : 0;
            myResult = Spacing.createDependentLFSpacing(spaces, spaces, dependence, mySettings.KEEP_LINE_BREAKS,
                mySettings.KEEP_BLANK_LINES_IN_CODE
            );
        }
        else {
            createSpaceInCode(space);
        }
    }

    @Override
    public void visitElement(PsiElement element) {
        if (myRole1 == ChildRole.MODIFIER_LIST) {
            processModifierList();
        }
        else if (myRole1 == ChildRole.OPERATION_SIGN) {
            createSpaceInCode(mySettings.SPACE_AROUND_UNARY_OPERATOR);
        }
        else if (myType2 == JavaDocTokenType.DOC_COMMENT_LEADING_ASTERISKS) {
            createSpaceProperty(false, true, 0);
        }
        else if (myRole1 == ChildRole.COMMA) {
            createSpaceInCode(mySettings.SPACE_AFTER_COMMA);
        }
        else if (myRole2 == ChildRole.COMMA) {
            createSpaceInCode(mySettings.SPACE_BEFORE_COMMA);
        }
        else if ((myType1 == JavaDocTokenType.DOC_TAG_VALUE_TOKEN || myType1 == JavaDocElementType.DOC_TAG_VALUE_ELEMENT) &&
            (myType2 == JavaDocTokenType.DOC_TAG_VALUE_TOKEN || myType2 == JavaDocElementType.DOC_TAG_VALUE_ELEMENT)) {
            createSpaceInCode(true);
        }
    }

    @Override
    public void visitClassObjectAccessExpression(PsiClassObjectAccessExpression expression) {
        if (myRole1 == ChildRole.TYPE && myRole2 == ChildRole.DOT ||
            myRole1 == ChildRole.DOT && myRole2 == ChildRole.CLASS_KEYWORD) {
            createSpaceInCode(false);
        }
    }

    @Override
    @RequiredReadAction
    public void visitExpressionList(PsiExpressionList list) {
        if (myRole1 == ChildRole.LPARENTH && myRole2 == ChildRole.RPARENTH) {
            createSpaceInCode(mySettings.SPACE_WITHIN_EMPTY_METHOD_CALL_PARENTHESES);
        }
        else if (myRole2 == ChildRole.RPARENTH) {
            boolean space = myRole1 == ChildRole.COMMA || mySettings.SPACE_WITHIN_METHOD_CALL_PARENTHESES;
            if (mySettings.CALL_PARAMETERS_RPAREN_ON_NEXT_LINE && list.getExpressionCount() > 1) {
                createSpaceWithLinefeedIfListWrapped(list, space);
                return;
            }
            createSpaceInCode(space);
        }
        else if (myRole1 == ChildRole.LPARENTH) {
            boolean space = mySettings.SPACE_WITHIN_METHOD_CALL_PARENTHESES;
            if (mySettings.CALL_PARAMETERS_LPAREN_ON_NEXT_LINE && list.getExpressionCount() > 1) {
                createSpaceWithLinefeedIfListWrapped(list, space);
                return;
            }
            createSpaceInCode(space);
        }
        else if (myRole1 == ChildRole.COMMA) {
            createSpaceInCode(mySettings.SPACE_AFTER_COMMA);
        }
        else if (myRole2 == ChildRole.COMMA) {
            createSpaceInCode(mySettings.SPACE_BEFORE_COMMA);
        }
    }

    @Override
    public void visitCaseLabelElementList(PsiCaseLabelElementList list) {
        if (myType1 == JavaTokenType.COMMA) {
            createSpaceInCode(mySettings.SPACE_AFTER_COMMA);
        }
        else if (myType2 == JavaTokenType.COMMA) {
            createSpaceInCode(mySettings.SPACE_BEFORE_COMMA);
        }
    }

    @RequiredReadAction
    private void createSpaceWithLinefeedIfListWrapped(PsiExpressionList list, boolean space) {
        PsiExpression[] expressions = list.getExpressions();
        int length = expressions.length;
        assert length > 1;

        List<TextRange> ranges = new ArrayList<>();
        for (int i = 0; i < length - 1; i++) {
            int startOffset = expressions[i].getTextRange().getEndOffset();
            int endOffset = expressions[i + 1].getTextRange().getStartOffset();
            ranges.add(new TextRange(startOffset, endOffset));
        }

        int spaces = space ? 1 : 0;
        myResult =
            Spacing.createDependentLFSpacing(spaces, spaces, ranges, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
    }

    @Override
    @RequiredReadAction
    public void visitSynchronizedStatement(PsiSynchronizedStatement statement) {
        if (myRole1 == ChildRole.SYNCHRONIZED_KEYWORD || myRole2 == ChildRole.LPARENTH) {
            createSpaceInCode(mySettings.SPACE_BEFORE_SYNCHRONIZED_PARENTHESES);
        }
        else if (myRole1 == ChildRole.LPARENTH || myRole2 == ChildRole.RPARENTH) {
            createSpaceInCode(mySettings.SPACE_WITHIN_SYNCHRONIZED_PARENTHESES);
        }
        else if (myRole2 == ChildRole.BLOCK) {
            myResult = getSpaceBeforeLBrace(myChild2, mySettings.SPACE_BEFORE_SYNCHRONIZED_LBRACE, null);
        }
    }

    @Override
    public void visitSwitchLabelStatement(PsiSwitchLabelStatement statement) {
        if (myType1 == JavaTokenType.CASE_KEYWORD) {
            createSpaceProperty(true, false, 0);
        }
        else if (myType2 == JavaTokenType.COLON) {
            createSpaceProperty(false, false, 0);
        }
        else if (myType1 == JavaTokenType.WHEN_KEYWORD || myType2 == JavaTokenType.WHEN_KEYWORD) {
            createSpaceInCode(true);
        }
    }

    @Override
    @RequiredReadAction
    public void visitSwitchLabeledRuleStatement(PsiSwitchLabeledRuleStatement statement) {
        if (myType1 == JavaTokenType.ARROW && myType2 == JavaElementType.BLOCK_STATEMENT) {
            myResult = getSpaceBeforeLBrace(myChild2, true, null);
        }
        else if (myType1 == JavaTokenType.CASE_KEYWORD || myType1 == JavaTokenType.ARROW || myType2 == JavaTokenType.ARROW) {
            createSpaceProperty(true, false, 0);
        }
        else if (myType1 == JavaTokenType.WHEN_KEYWORD || myType2 == JavaTokenType.WHEN_KEYWORD) {
            createSpaceInCode(true);
        }
    }

    @Override
    @RequiredReadAction
    public void visitSwitchStatement(PsiSwitchStatement statement) {
        processSwitchBlock();
    }

    @Override
    @RequiredReadAction
    public void visitSwitchExpression(PsiSwitchExpression expression) {
        processSwitchBlock();
    }

    @RequiredReadAction
    private void processSwitchBlock() {
        if (myType1 == JavaTokenType.SWITCH_KEYWORD && myType2 == JavaTokenType.LPARENTH) {
            createSpaceProperty(mySettings.SPACE_BEFORE_SWITCH_PARENTHESES, false, 0);
        }
        else if (myType1 == JavaTokenType.LPARENTH || myType2 == JavaTokenType.RPARENTH) {
            createSpaceInCode(mySettings.SPACE_WITHIN_SWITCH_PARENTHESES);
        }
        else if (myType2 == JavaElementType.CODE_BLOCK) {
            myResult = getSpaceBeforeLBrace(myChild2, mySettings.SPACE_BEFORE_SWITCH_LBRACE, null);
        }
    }

    @Override
    public void visitLambdaExpression(PsiLambdaExpression expression) {
        boolean spaceAroundArrow = mySettings.SPACE_AROUND_LAMBDA_ARROW;
        int braceStyle = mySettings.LAMBDA_BRACE_STYLE;

        if (myType1 == JavaTokenType.ARROW && myType2 == JavaElementType.CODE_BLOCK &&
            (braceStyle == NEXT_LINE || braceStyle == NEXT_LINE_SHIFTED || braceStyle == NEXT_LINE_SHIFTED2)) {
            int space = spaceAroundArrow ? 1 : 0;
            myResult = Spacing.createSpacing(space, space, 1, mySettings.KEEP_LINE_BREAKS, 0);
        }
        else if (myType1 == JavaTokenType.ARROW || myType2 == JavaTokenType.ARROW) {
            createSpaceInCode(spaceAroundArrow);
        }
    }

    @Override
    public void visitModule(PsiJavaModule module) {
        if (myType2 == JavaTokenType.RBRACE || ElementType.JAVA_MODULE_STATEMENT_BIT_SET.contains(myType2)) {
            myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
        }
        else if (myType1 == JavaElementType.MODULE_REFERENCE || myType2 == JavaElementType.MODULE_REFERENCE) {
            createSpaceInCode(true);
        }
        else if (myType1 == JavaElementType.MODIFIER_LIST) {
            processModifierList();
        }
    }

    @Override
    public void visitModuleStatement(PsiStatement statement) {
        if (myType1 == JavaElementType.MODULE_REFERENCE) {
            createSpaceInCode(myType2 != JavaTokenType.SEMICOLON && myType2 != JavaTokenType.COMMA);
        }
        if (myType2 == JavaElementType.MODULE_REFERENCE) {
            createSpaceInCode(true);
        }
    }

    @Override
    public void visitMethodReferenceExpression(PsiMethodReferenceExpression expression) {
        if (myType1 == JavaTokenType.DOUBLE_COLON || myType2 == JavaTokenType.DOUBLE_COLON) {
            createSpaceInCode(mySettings.SPACE_AROUND_METHOD_REF_DBL_COLON);
        }
    }

    @Override
    @RequiredReadAction
    public void visitForStatement(PsiForStatement statement) {
        if (myRole2 == ChildRole.LPARENTH) {
            createSpaceInCode(mySettings.SPACE_BEFORE_FOR_PARENTHESES);
        }
        else if (myRole1 == ChildRole.LPARENTH) {
            ASTNode rParenth = findFrom(myChild2, JavaTokenType.RPARENTH, true);
            if (rParenth == null) {
                createSpaceInCode(mySettings.SPACE_WITHIN_FOR_PARENTHESES);
            }
            else {
                createParenthSpace(
                    mySettings.FOR_STATEMENT_LPAREN_ON_NEXT_LINE,
                    mySettings.SPACE_WITHIN_FOR_PARENTHESES,
                    new TextRange(myChild1.getTextRange().getStartOffset(), rParenth.getTextRange().getEndOffset())
                );
                if (myType2 == JavaElementType.EMPTY_STATEMENT) {
                    createSpaceInCode(mySettings.SPACE_BEFORE_SEMICOLON || mySettings.SPACE_WITHIN_FOR_PARENTHESES);
                }
            }
        }
        else if (myRole2 == ChildRole.RPARENTH) {
            ASTNode lParenth = findFrom(myChild2, JavaTokenType.LPARENTH, false);
            if (lParenth == null) {
                createSpaceInCode(mySettings.SPACE_WITHIN_FOR_PARENTHESES);
            }
            else {
                ASTNode prev = FormatterUtil.getPreviousLeaf(myChild2, TokenType.WHITE_SPACE, TokenType.ERROR_ELEMENT);
                if (prev != null && prev.getElementType() == JavaTokenType.SEMICOLON) {
                    // Handle empty 'initialization' or 'condition' section.
                    createSpaceInCode(mySettings.SPACE_AFTER_SEMICOLON);
                }
                else {
                    createParenthSpace(
                        mySettings.FOR_STATEMENT_RPAREN_ON_NEXT_LINE,
                        mySettings.SPACE_WITHIN_FOR_PARENTHESES,
                        new TextRange(lParenth.getTextRange().getStartOffset(), myChild2.getTextRange().getEndOffset())
                    );
                }
            }
        }
        else if (myRole1 == ChildRole.FOR_INITIALIZATION) {
            createSpaceInCode(mySettings.SPACE_AFTER_SEMICOLON);
        }
        else if (myRole1 == ChildRole.CONDITION) {
            createSpaceInCode(mySettings.SPACE_BEFORE_SEMICOLON);
        }
        else if (myRole1 == ChildRole.FOR_SEMICOLON) {
            createSpaceInCode(mySettings.SPACE_AFTER_SEMICOLON);
        }
        else if (myRole2 == ChildRole.LOOP_BODY || myType2 == JavaElementType.CODE_BLOCK) {
            processLoopBody();
        }
    }

    @RequiredReadAction
    private void processLoopBody() {
        if (myType2 == JavaElementType.BLOCK_STATEMENT) {
            myResult = getSpaceBeforeLBrace(myChild2, mySettings.SPACE_BEFORE_FOR_LBRACE, null);
        }
        else if (mySettings.KEEP_CONTROL_STATEMENT_IN_ONE_LINE) {
            myResult = Spacing.createDependentLFSpacing(1, 1, myParent.getTextRange(), false, mySettings.KEEP_BLANK_LINES_IN_CODE);
        }
        else {
            myResult = Spacing.createSpacing(0, 0, 1, false, mySettings.KEEP_BLANK_LINES_IN_CODE);
        }
    }

    private static
    @Nullable
    ASTNode findFrom(ASTNode current, IElementType expected, boolean forward) {
        for (ASTNode node = current; node != null; node = forward ? node.getTreeNext() : node.getTreePrev()) {
            if (node.getElementType() == expected) {
                return node;
            }
        }
        return null;
    }

    @Override
    @RequiredReadAction
    public void visitCatchSection(PsiCatchSection section) {
        if (myRole2 == ChildRole.CATCH_BLOCK) {
            myResult = getSpaceBeforeLBrace(myChild2, mySettings.SPACE_BEFORE_CATCH_LBRACE, null);
        }
        else if (myRole2 == ChildRole.CATCH_BLOCK_PARAMETER_LPARENTH) {
            createSpaceInCode(mySettings.SPACE_BEFORE_CATCH_PARENTHESES);
        }
        else if (myRole1 == ChildRole.CATCH_BLOCK_PARAMETER_LPARENTH || myRole2 == ChildRole.CATCH_BLOCK_PARAMETER_RPARENTH) {
            createSpaceInCode(mySettings.SPACE_WITHIN_CATCH_PARENTHESES);
        }
    }

    @Override
    @RequiredReadAction
    public void visitResourceList(PsiResourceList resourceList) {
        if (myType1 == JavaTokenType.LPARENTH && myType2 == JavaTokenType.RPARENTH) {
            createParenthSpace(mySettings.RESOURCE_LIST_RPAREN_ON_NEXT_LINE, false);
        }
        else if (myType1 == JavaTokenType.LPARENTH) {
            createParenthSpace(mySettings.RESOURCE_LIST_LPAREN_ON_NEXT_LINE, mySettings.SPACE_WITHIN_TRY_PARENTHESES);
        }
        else if (myType2 == JavaTokenType.RPARENTH) {
            createParenthSpace(mySettings.RESOURCE_LIST_RPAREN_ON_NEXT_LINE, mySettings.SPACE_WITHIN_TRY_PARENTHESES);
        }
        else if (myType1 == JavaTokenType.SEMICOLON) {
            createSpaceInCode(mySettings.SPACE_AFTER_SEMICOLON);
        }
        else if (myType2 == JavaTokenType.SEMICOLON) {
            createSpaceInCode(mySettings.SPACE_BEFORE_SEMICOLON);
        }
    }

    @Override
    public void visitReferenceParameterList(PsiReferenceParameterList list) {
        if (myRole1 == ChildRole.LT_IN_TYPE_LIST && myRole2 == ChildRole.GT_IN_TYPE_LIST
            || myRole1 == ChildRole.TYPE_IN_REFERENCE_PARAMETER_LIST && myRole2 == ChildRole.COMMA) {
            createSpaceInCode(false);
        }
        else if (myRole1 == ChildRole.LT_IN_TYPE_LIST && myRole2 == ChildRole.TYPE_IN_REFERENCE_PARAMETER_LIST) {
            createSpaceInCode(myJavaSettings.get(JavaCodeStyle.SPACES_WITHIN_ANGLE_BRACKETS));
        }
        else if (myRole1 == ChildRole.COMMA && myRole2 == ChildRole.TYPE_IN_REFERENCE_PARAMETER_LIST) {
            createSpaceInCode(mySettings.SPACE_AFTER_COMMA_IN_TYPE_ARGUMENTS);
        }
        else if (myRole2 == ChildRole.GT_IN_TYPE_LIST) {
            createSpaceInCode(myJavaSettings.get(JavaCodeStyle.SPACES_WITHIN_ANGLE_BRACKETS));
        }
    }

    @Override
    public void visitTypeCastExpression(PsiTypeCastExpression expression) {
        if (myRole1 == ChildRole.LPARENTH || myRole2 == ChildRole.RPARENTH) {
            createSpaceInCode(mySettings.SPACE_WITHIN_CAST_PARENTHESES);
        }
        else if (myRole1 == ChildRole.RPARENTH) {
            createSpaceInCode(mySettings.SPACE_AFTER_TYPE_CAST);
        }
    }

    private void createSpaceProperty(boolean space, int keepBlankLines) {
        createSpaceProperty(space, mySettings.KEEP_LINE_BREAKS, keepBlankLines);
    }

    private void createSpaceProperty(boolean space, boolean keepLineBreaks, int keepBlankLines) {
        createSpaceProperty(space, keepLineBreaks, 0, keepBlankLines);
    }

    private void createSpaceProperty(boolean space, boolean keepLineBreaks, int minLineFeeds, int keepBlankLines) {
        ASTNode prev = getPrevElementType(myChild2);
        if (prev != null && prev.getElementType() == JavaTokenType.END_OF_LINE_COMMENT) {
            myResult = Spacing.createSpacing(0, 0, 1, mySettings.KEEP_LINE_BREAKS, mySettings.KEEP_BLANK_LINES_IN_CODE);
        }
        else {
            if (!space && !canStickChildrenTogether(myChild1, myChild2)) {
                space = true;
            }
            myResult = Spacing.createSpacing(space ? 1 : 0, space ? 1 : 0, minLineFeeds, keepLineBreaks, keepBlankLines);
        }
    }

    @Override
    public void visitReferenceList(PsiReferenceList list) {
        if (myRole1 == ChildRole.COMMA) {
            createSpaceInCode(true);
        }
        else if (myRole2 == ChildRole.COMMA) {
            createSpaceInCode(false);
        }
        else if (myRole1 == ChildRole.AMPERSAND_IN_BOUNDS_LIST || myRole2 == ChildRole.AMPERSAND_IN_BOUNDS_LIST) {
            createSpaceInCode(myJavaSettings.get(JavaCodeStyle.SPACE_AROUND_TYPE_BOUNDS_IN_TYPE_PARAMETERS));
        }
        else if (REF_LIST_KEYWORDS.contains(myType1) || REF_LIST_KEYWORDS.contains(myType2)) {
            createSpaceInCode(true);
        }
    }

    @Override
    public void visitReferenceExpression(PsiReferenceExpression expression) {
        visitReferenceElement(expression);
    }

    @Override
    public void visitConditionalExpression(PsiConditionalExpression expression) {
        if (myRole2 == ChildRole.QUEST) {
            createSpaceInCode(mySettings.SPACE_BEFORE_QUEST);
        }
        else if (myRole1 == ChildRole.QUEST) {
            createSpaceInCode(mySettings.SPACE_AFTER_QUEST);
        }
        else if (myRole2 == ChildRole.COLON) {
            createSpaceInCode(mySettings.SPACE_BEFORE_COLON);
        }
        else if (myRole1 == ChildRole.COLON) {
            createSpaceInCode(mySettings.SPACE_AFTER_COLON);
        }
    }

    @Override
    public void visitStatement(PsiStatement statement) {
        if (myRole2 == ChildRole.CLOSING_SEMICOLON &&
            isAllowedToMoveSemicolonInLongCallChain()) {
            myResult =
                Spacing.createDependentLFSpacing(
                    0,
                    0,
                    myChild1.getTextRange(),
                    mySettings.KEEP_LINE_BREAKS,
                    mySettings.KEEP_BLANK_LINES_IN_CODE
                );
        }
        else if (myRole2 == ChildRole.CLOSING_SEMICOLON) {
            createSpaceInCode(false);
        }

//    if (statement instanceof JspClassLevelDeclarationStatement) {
//      processClassBody();
//    }
    }

    @Override
    public void visitReturnStatement(PsiReturnStatement statement) {
        if (myType2 == JavaTokenType.SEMICOLON) {
            createSpaceInCode(false);
        }
        else if (myRole1 == ChildRole.RETURN_KEYWORD) {
            createSpaceInCode(true);
        }
        else {
            super.visitReturnStatement(statement);
        }
    }

    @Override
    public void visitMethodCallExpression(PsiMethodCallExpression expression) {
        if (myRole2 == ChildRole.ARGUMENT_LIST) {
            createSpaceInCode(mySettings.SPACE_BEFORE_METHOD_CALL_PARENTHESES);
        }
    }

    @Override
    public void visitTypeParameter(PsiTypeParameter classParameter) {
        createSpaceInCode(true);
    }

    @Override
    public void visitTypeElement(PsiTypeElement type) {
        if (myType1 == JavaElementType.ANNOTATION || myType2 == JavaElementType.ANNOTATION) {
            createSpaceInCode(true);
        }
        else if (myType2 == JavaTokenType.ELLIPSIS || myType2 == JavaTokenType.LBRACKET || myType2 == JavaTokenType.RBRACKET) {
            createSpaceInCode(false);
        }
        else if (type.getType() instanceof PsiDisjunctionType) {
            createSpaceInCode(mySettings.SPACE_AROUND_BITWISE_OPERATORS);
        }
        else {
            createSpaceInCode(true);
        }
    }

    @Override
    public void visitDeclarationStatement(PsiDeclarationStatement declarationStatement) {
        if (myRole2 == ChildRole.COMMA) {
            createSpaceProperty(false, false, mySettings.KEEP_BLANK_LINES_IN_CODE);
        }
        else if (myRole1 == ChildRole.COMMA) {
            createSpaceInCode(true);
        }
    }

    @Override
    public void visitTypeParameterList(PsiTypeParameterList list) {
        if (myRole1 == ChildRole.LT_IN_TYPE_LIST || myRole2 == ChildRole.GT_IN_TYPE_LIST) {
            createSpaceInCode(myJavaSettings.get(JavaCodeStyle.SPACES_WITHIN_ANGLE_BRACKETS));
        }
        else if (myRole1 == ChildRole.COMMA) {
            createSpaceInCode(mySettings.SPACE_AFTER_COMMA);
        }
    }

    @Override
    public void visitReferenceElement(PsiJavaCodeReferenceElement reference) {
        if (myRole1 == ChildRole.REFERENCE_PARAMETER_LIST && myRole2 == ChildRole.REFERENCE_NAME) {
            createSpaceInCode(myJavaSettings.get(JavaCodeStyle.SPACE_AFTER_CLOSING_ANGLE_BRACKET_IN_TYPE_ARGUMENT));
        }
        else if (myRole2 == ChildRole.REFERENCE_PARAMETER_LIST) {
            createSpaceInCode(mySettings.SPACE_BEFORE_TYPE_PARAMETER_LIST);
        }
        else if (myRole2 == ChildRole.DOT || myRole1 == ChildRole.DOT) {
            createSpaceInCode(false);
        }
        else if (myType1 == JavaElementType.ANNOTATION) {
            createSpaceInCode(true);
        }
    }

    @Override
    public void visitAnnotation(PsiAnnotation annotation) {
        if (myRole2 == ChildRole.PARAMETER_LIST) {
            createSpaceInCode(mySettings.SPACE_BEFORE_ANOTATION_PARAMETER_LIST);
        }
        else if (myType1 == JavaTokenType.AT && myType2 == JavaElementType.JAVA_CODE_REFERENCE) {
            createSpaceInCode(false);
        }
    }

    @Override
    @RequiredReadAction
    public void visitClassInitializer(PsiClassInitializer initializer) {
        if (myType2 == JavaElementType.CODE_BLOCK) {
            myResult = getSpaceBeforeLBrace(myChild2, mySettings.SPACE_BEFORE_METHOD_LBRACE, null);
        }
    }

    @Override
    @RequiredReadAction
    public void visitAnnotationParameterList(PsiAnnotationParameterList list) {
        if (myRole1 == ChildRole.LPARENTH && myRole2 == ChildRole.RPARENTH) {
            createSpaceInCode(false);
        }
        // There is a possible case that annotation key-value pair is used in 'shorten' form (with implicit name 'values'). It's also
        // possible that target value is surrounded by curly braces. We want to define child role accordingly then.
        else if (myRole1 == ChildRole.LPARENTH &&
            mySettings.SPACE_BEFORE_ANNOTATION_ARRAY_INITIALIZER_LBRACE &&
            myRole2 == ChildRole.ANNOTATION_VALUE) {
            createSpaceInCode(true);
        }
        else if (myRole1 == ChildRole.LPARENTH && myType2 == JavaElementType.NAME_VALUE_PAIR && myJavaSettings.get(JavaCodeStyle.NEW_LINE_AFTER_LPAREN_IN_ANNOTATION)) {
            int spacesCount = mySettings.SPACE_BEFORE_ANNOTATION_ARRAY_INITIALIZER_LBRACE ? 1 : 0;
            myResult = Spacing.createDependentLFSpacing(
                spacesCount,
                spacesCount,
                myParent.getTextRange(),
                mySettings.KEEP_LINE_BREAKS,
                mySettings.KEEP_BLANK_LINES_IN_CODE
            );
        }
        else if (myType1 == JavaElementType.NAME_VALUE_PAIR && myRole2 == ChildRole.RPARENTH && myJavaSettings.get(JavaCodeStyle.RPAREN_ON_NEW_LINE_IN_ANNOTATION)) {
            myResult = Spacing.createDependentLFSpacing(
                0,
                0,
                myParent.getTextRange(),
                mySettings.KEEP_LINE_BREAKS,
                mySettings.KEEP_BLANK_LINES_IN_CODE
            );
        }
        else if (myRole1 == ChildRole.LPARENTH || myRole2 == ChildRole.RPARENTH) {
            createSpaceInCode(mySettings.SPACE_WITHIN_ANNOTATION_PARENTHESES);
        }
        else if (myRole2 == ChildRole.COMMA) {
            createSpaceInCode(false);
        }
        else if (myRole1 == ChildRole.COMMA) {
            createSpaceInCode(true);
        }
    }

    @Override
    public void visitNameValuePair(PsiNameValuePair pair) {
        if (myRole1 == ChildRole.OPERATION_SIGN || myRole2 == ChildRole.OPERATION_SIGN) {
            createSpaceInCode(myJavaSettings.get(JavaCodeStyle.SPACE_AROUND_ANNOTATION_EQ));
        }
    }

    @Override
    @RequiredReadAction
    public void visitAnnotationArrayInitializer(PsiArrayInitializerMemberValue initializer) {
        visitArrayInitializer();
    }

    @RequiredReadAction
    private void visitArrayInitializer() {
        if (myRole1 == ChildRole.LBRACE) {
            if (mySettings.ARRAY_INITIALIZER_LBRACE_ON_NEXT_LINE) {
                int spaces;
                if (myRole2 != ChildRole.RBRACE) {
                    spaces = mySettings.SPACE_WITHIN_ARRAY_INITIALIZER_BRACES ? 1 : 0;
                }
                else {
                    spaces = mySettings.SPACE_WITHIN_EMPTY_ARRAY_INITIALIZER_BRACES ? 1 : 0;
                }
                myResult = Spacing.createDependentLFSpacing(spaces, spaces, myParent.getTextRange(), mySettings.KEEP_LINE_BREAKS,
                    mySettings.KEEP_BLANK_LINES_IN_CODE
                );
            }
            else {
                boolean addSpace = (myRole2 != ChildRole.RBRACE)
                    ? mySettings.SPACE_WITHIN_ARRAY_INITIALIZER_BRACES
                    : mySettings.SPACE_WITHIN_EMPTY_ARRAY_INITIALIZER_BRACES;
                createSpaceProperty(addSpace, mySettings.KEEP_BLANK_LINES_IN_CODE);
            }
        }
        else if (myRole2 == ChildRole.LBRACE) {
            createSpaceInCode(mySettings.SPACE_BEFORE_ARRAY_INITIALIZER_LBRACE);
        }
        else if (myRole2 == ChildRole.RBRACE) {
            if (mySettings.ARRAY_INITIALIZER_RBRACE_ON_NEXT_LINE) {
                int spaces = mySettings.SPACE_WITHIN_ARRAY_INITIALIZER_BRACES ? 1 : 0;
                myResult = Spacing.createDependentLFSpacing(spaces, spaces, myParent.getTextRange(), mySettings.KEEP_LINE_BREAKS,
                    mySettings.KEEP_BLANK_LINES_BEFORE_RBRACE
                );
            }
            else {
                createSpaceProperty(mySettings.SPACE_WITHIN_ARRAY_INITIALIZER_BRACES, mySettings.KEEP_BLANK_LINES_BEFORE_RBRACE);
            }
        }
        else if (myRole1 == ChildRole.COMMA) {
            createSpaceInCode(mySettings.SPACE_AFTER_COMMA);
        }
        else if (myRole2 == ChildRole.COMMA) {
            createSpaceInCode(mySettings.SPACE_BEFORE_COMMA);
        }
    }

    @Override
    @RequiredReadAction
    public void visitEnumConstant(PsiEnumConstant enumConstant) {
        if (myRole2 == ChildRole.ARGUMENT_LIST) {
            createSpaceInCode(mySettings.SPACE_BEFORE_METHOD_CALL_PARENTHESES);
        }
        else if (myRole2 == ChildRole.ANONYMOUS_CLASS) {
            myResult = getSpaceBeforeLBrace(myChild2, mySettings.SPACE_BEFORE_CLASS_LBRACE, null);
        }
        else if (myRole1 == ChildRole.MODIFIER_LIST && myRole2 == ChildRole.NAME) {
            createSpaceInCode(true);
        }
        else if (myRole1 == ChildRole.DOC_COMMENT && myRole2 == ChildRole.NAME) {
            createParenthSpace(true, true);
        }
    }

    @Override
    public void visitDocTag(PsiDocTag tag) {
        if (myType1 == JavaDocTokenType.DOC_TAG_NAME && myType2 == JavaDocElementType.DOC_TAG_VALUE_ELEMENT) {
            myResult = Spacing.createSpacing(1, 1, 0, false, 0);
        }
    }

    @Override
    public void visitAssertStatement(PsiAssertStatement statement) {
        if (myType1 == JavaTokenType.ASSERT_KEYWORD) {
            createSpaceInCode(true);
        }
        else if (myType1 == JavaTokenType.COLON) {
            createSpaceInCode(mySettings.SPACE_AFTER_COLON);
        }
        else if (myType2 == JavaTokenType.COLON) {
            createSpaceInCode(mySettings.SPACE_BEFORE_COLON);
        }
    }

    @Override
    public void visitParameter(PsiParameter parameter) {
        if (myRole1 == ChildRole.TYPE || myRole1 == ChildRole.MODIFIER_LIST) {
            createSpaceInCode(true);
        }
    }

    @Override
    public void visitRecordComponent(PsiRecordComponent recordComponent) {
        if (myType1 == JavaElementType.TYPE && myType2 == JavaTokenType.IDENTIFIER) {
            createSpaceInCode(true);
        }
        else if (myType1 == JavaElementType.MODIFIER_LIST && myType2 == JavaElementType.TYPE) {
            createSpaceInCode(true);
        }
    }

    @Override
    public void visitSnippetAttribute(PsiSnippetAttribute attribute) {
        createSpaceInCode(true);
    }

    @Override
    public void visitSnippetTag(PsiSnippetDocTag snippetDocTag) {
        if (myType1 == JavaDocTokenType.DOC_TAG_NAME && myType2 == JavaDocElementType.DOC_SNIPPET_TAG_VALUE) {
            createSpaceInCode(true);
        }
    }

    @Override
    public void visitSnippetAttributeList(PsiSnippetAttributeList attributeList) {
        if (myType1 == JavaDocElementType.DOC_SNIPPET_ATTRIBUTE && myType2 == JavaDocElementType.DOC_SNIPPET_ATTRIBUTE) {
            createSpaceInCode(true);
        }
    }

    @Override
    public void visitDeconstructionPattern(PsiDeconstructionPattern deconstructionPattern) {
        if (myType1 == JavaElementType.TYPE && myType2 == JavaElementType.DECONSTRUCTION_LIST) {
            createSpaceInCode(myJavaSettings.get(JavaCodeStyle.SPACE_BEFORE_DECONSTRUCTION_LIST));
        }
        else if (myType1 == JavaElementType.DECONSTRUCTION_LIST && myType2 == JavaElementType.DECONSTRUCTION_PATTERN_VARIABLE) {
            createSpaceInCode(true);
        }
    }

    @RequiredReadAction
    public static Spacing getSpacing(Block node, CommonCodeStyleSettings settings, CodeStyleValues javaSettings) {
        return new JavaSpacePropertyProcessor(node, settings, javaSettings).myResult;
    }

    public static boolean canStickChildrenTogether(ASTNode child1, ASTNode child2) {
        if (child1 == null ||
            child2 == null ||
            child1.getElementType() == TokenType.WHITE_SPACE ||
            child2.getElementType() == TokenType.WHITE_SPACE) {
            return true;
        }

        ASTNode token1 = TreeUtil.findLastLeaf(child1);
        ASTNode token2 = TreeUtil.findFirstLeaf(child2);
        LOG.assertTrue(token1 != null);
        LOG.assertTrue(token2 != null);

        IElementType type1 = token1.getElementType();
        IElementType type2 = token2.getElementType();
        if (!(type1 instanceof IJavaElementType && type2 instanceof IJavaElementType)) {
            return true;
        }

        // A workaround for IDEA-197644. The lexer below generates GT,EQ instead of GE.
        if (type1 == JavaTokenType.GE || type2 == JavaTokenType.GE) {
            return true;
        }
        // for >> lexer generates > and >, we need to handle it separately (IDEA-287538)
        if (type1 == JavaTokenType.GTGT && type2 != JavaTokenType.GT && type2 != JavaTokenType.EQ) {
            return true;
        }
        if (type1 != JavaTokenType.GT && type2 == JavaTokenType.GTGT) {
            return true;
        }

        // Because 21 Preview is not the highest language level.
        if (ElementType.STRING_TEMPLATE_FRAGMENTS.contains(type1) || ElementType.STRING_TEMPLATE_FRAGMENTS.contains(type2)) {
            return true;
        }

        Pair<IElementType, IElementType> key = pair(type1, type2);
        Boolean result = ourTokenStickingMatrix.get(key);

        if (result == null) {
            Lexer lexer = new JavaLexer(LanguageLevel.HIGHEST);
            String text1 = unescapeTokenText(token1, type1), text2 = unescapeTokenText(token2, type2);
            lexer.start(text1 + text2);
            IElementType reparsedType1 = lexer.getTokenType();
            String reparsedText1 = lexer.getTokenText();
            lexer.advance();
            IElementType reparsedType2 = lexer.getTokenType();
            String reparsedText2 = lexer.getTokenText();
            result = sameTokens(type1, text1, reparsedType1, reparsedText1) && sameTokens(type2, text2, reparsedType2, reparsedText2);
            ourTokenStickingMatrix.put(key, result);
        }

        return result;
    }

    private static String unescapeTokenText(ASTNode token, IElementType type) {
        String text = token.getText();
        if (ESCAPED_TOKENS.contains(type) && StringUtil.startsWithChar(text, '&')) {
            text = StringUtil.unescapeXml(text);
        }
        return text;
    }

    private boolean isAllowedToMoveSemicolonInLongCallChain() {
        if (!myJavaSettings.get(JavaCodeStyle.WRAP_SEMICOLON_AFTER_CALL_CHAIN)) {
            return false;
        }

        if (!(myChild1 instanceof PsiMethodCallExpression) || myType1 != JavaElementType.METHOD_CALL_EXPRESSION) {
            return false;
        }

        if (isInsidePsiForStatement()) {
            return false;
        }

        List<ASTNode> nodes = new ArrayList<>();
        JavaFormatterUtil.collectCallExpressionNodes(nodes, myChild1);

        return ChainMethodCallsBlockBuilder.isLongCallChain(nodes, mySettings, myJavaSettings);
    }

    private static boolean sameTokens(IElementType type, String text, IElementType reparsedType, String reparsedText) {
        return reparsedType == type ||
            reparsedType == JavaTokenType.IDENTIFIER && ElementType.KEYWORD_BIT_SET.contains(type) && Objects.equals(text, reparsedText);
    }
}