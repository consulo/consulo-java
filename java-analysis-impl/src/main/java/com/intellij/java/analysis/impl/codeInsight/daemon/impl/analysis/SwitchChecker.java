// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package com.intellij.java.analysis.impl.codeInsight.daemon.impl.analysis;

import com.intellij.java.analysis.codeInsight.intention.QuickFixFactory;
import com.intellij.java.language.JavaFeature;
import com.intellij.java.language.LanguageLevel;
import com.intellij.java.language.impl.codeInsight.daemon.JavaErrorBundle;
import com.intellij.java.language.impl.psi.controlFlow.AnalysisCanceledException;
import com.intellij.java.language.impl.psi.controlFlow.ControlFlow;
import com.intellij.java.language.impl.psi.controlFlow.ControlFlowFactory;
import com.intellij.java.language.impl.psi.controlFlow.ControlFlowOptions;
import com.intellij.java.language.impl.psi.controlFlow.ControlFlowUtil;
import com.intellij.java.language.impl.psi.controlFlow.LocalsOrMyInstanceFieldsControlFlowPolicy;
import com.intellij.java.language.impl.psi.util.JavaPsiPatternUtil;
import com.intellij.java.language.impl.psi.util.JavaPsiSwitchUtil;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.ConstantExpressionUtil;
import com.intellij.java.language.psi.util.ExpressionUtil;
import com.intellij.java.language.psi.util.JavaElementKind;
import com.intellij.java.language.psi.util.PsiUtil;
import com.intellij.java.language.psi.util.TypeConversionUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.document.util.TextRange;
import consulo.java.language.impl.localize.JavaErrorLocalize;
import consulo.java.language.localize.JavaCompilationErrorLocalize;
import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.language.editor.rawHighlight.HighlightInfoType;
import consulo.language.psi.PsiComment;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiErrorElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiWhiteSpace;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.SmartList;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static com.intellij.java.language.impl.psi.util.JavaPatternExhaustivenessUtil.hasExhaustivenessError;

final class SwitchChecker {
    private final LanguageLevel myLanguageLevel;
    private final PsiFile myFile;
    private final Consumer<HighlightInfo.Builder> mySink;
    private final BooleanSupplier myHasErrorResults;
    private boolean myReported;

    SwitchChecker(LanguageLevel languageLevel, PsiFile file, Consumer<HighlightInfo.Builder> sink, BooleanSupplier hasErrorResults) {
        myLanguageLevel = languageLevel;
        myFile = file;
        mySink = sink;
        myHasErrorResults = hasErrorResults;
    }

    @RequiredReadAction
    void checkSwitchBlock(PsiSwitchBlock block) {
        if (!hasErrorResults()) {
            checkSwitchBlockStatements(block);
        }
        if (!hasErrorResults()) {
            checkSwitchSelectorType(block);
        }
        if (!hasErrorResults()) {
            checkLabelSelectorCompatibility(block);
        }
        if (!hasErrorResults()) {
            checkDuplicates(block);
        }
        if (!hasErrorResults()) {
            checkFallthroughLegality(block);
        }
        if (!hasErrorResults()) {
            checkDominance(block);
        }
        if (!hasErrorResults()) {
            checkNoDefaultBranchAllowed(block);
        }
        if (!hasErrorResults()) {
            checkExhaustiveness(block);
        }
    }

    @RequiredReadAction
    private void checkSwitchBlockStatements(PsiSwitchBlock block) {
        PsiCodeBlock body = block.getBody();
        if (body == null) {
            return;
        }
        PsiElement first = PsiTreeUtil.skipWhitespacesAndCommentsForward(body.getLBrace());
        if (first != null && !(first instanceof PsiSwitchLabelStatementBase) && !PsiUtil.isJavaToken(first, JavaTokenType.RBRACE)) {
            reportSwitchLabelExpected(first);
        }
        PsiElement element = first;
        PsiStatement alien = null;
        boolean classicLabels = false;
        boolean enhancedLabels = false;
        boolean levelChecked = false;
        while (element != null && !PsiUtil.isJavaToken(element, JavaTokenType.RBRACE)) {
            if (element instanceof PsiSwitchLabeledRuleStatement) {
                if (!levelChecked) {
                    checkFeature(element, JavaFeature.ENHANCED_SWITCH);
                    if (hasErrorResults()) {
                        return;
                    }
                    levelChecked = true;
                }
                if (classicLabels) {
                    alien = (PsiStatement) element;
                    break;
                }
                enhancedLabels = true;
            }
            else if (element instanceof PsiStatement statement) {
                if (enhancedLabels) {
                    //let's not highlight twice
                    if (statement instanceof PsiSwitchLabelStatement labelStatement &&
                        labelStatement.getChildren().length != 0 &&
                        labelStatement.getChildren()[labelStatement.getChildren().length - 1] instanceof PsiErrorElement errorElement &&
                        errorElement.getErrorDescription().startsWith(JavaErrorBundle.message("expected.colon.or.arrow"))) {
                        break;
                    }
                    alien = statement;
                    break;
                }
                classicLabels = true;
            }

            if (!levelChecked && element instanceof PsiSwitchLabelStatementBase label) {
                @Nullable PsiCaseLabelElementList values = label.getCaseLabelElementList();
                if (values != null && values.getElementCount() > 1) {
                    checkFeature(values, JavaFeature.ENHANCED_SWITCH);
                    if (hasErrorResults()) {
                        return;
                    }
                    levelChecked = true;
                }
            }

            element = PsiTreeUtil.skipWhitespacesAndCommentsForward(element);
        }
        if (alien == null) {
            return;
        }
        if (enhancedLabels && !(alien instanceof PsiSwitchLabelStatementBase)) {
            reportSwitchLabelExpected(alien);
            return;
        }
        TextRange range = alien.getTextRange();
        if (alien instanceof PsiSwitchLabeledRuleStatement rule) {
            PsiCaseLabelElementList list = rule.getCaseLabelElementList();
            if (list != null) {
                range = TextRange.create(rule.getTextRange().getStartOffset(), list.getTextRange().getEndOffset());
            }
        }
        report(error(range, JavaCompilationErrorLocalize.switchDifferentCaseKinds()));
    }

    @RequiredReadAction
    private void reportSwitchLabelExpected(PsiElement element) {
        HighlightInfo.Builder builder = error(element, JavaCompilationErrorLocalize.switchLabelExpected());
        PsiSwitchLabeledRuleStatement previousRule = PsiTreeUtil.getPrevSiblingOfType(element, PsiSwitchLabeledRuleStatement.class);
        if (previousRule != null) {
            builder.registerFix(QuickFixFactory.getInstance().createWrapSwitchRuleStatementsIntoBlockFix(previousRule));
        }
        report(builder);
    }

    @RequiredReadAction
    private void checkSwitchSelectorType(PsiSwitchBlock block) {
        PsiExpression selector = block.getExpression();
        if (selector == null) {
            return;
        }
        PsiType selectorType = selector.getType();
        if (selectorType == null) {
            return;
        }
        JavaPsiSwitchUtil.SelectorKind kind = JavaPsiSwitchUtil.getSwitchSelectorKind(selectorType);

        JavaFeature requiredFeature = kind.getFeature();

        if ((kind == JavaPsiSwitchUtil.SelectorKind.INVALID || requiredFeature != null && !isApplicable(requiredFeature)) &&
            !PsiTreeUtil.hasErrorElements(block)) {
            LocalizeValue message = kind.getFeature() == null
                ? JavaCompilationErrorLocalize.switchSelectorTypeInvalid(JavaHighlightUtil.formatType(selectorType))
                : JavaCompilationErrorLocalize.switchSelectorTypeInvalidLevel(
                    JavaHighlightUtil.formatType(selectorType),
                    PsiUtil.getLanguageLevel(selector).getCompilerComplianceDefaultOption()
                );
            HighlightInfo.Builder builder = error(selector, message);
            registerFixesOnInvalidSelector(builder, selector);
            if (requiredFeature != null) {
                builder.registerFix(QuickFixFactory.getInstance().createIncreaseLanguageLevelFix(requiredFeature.getMinimumLevel()));
            }
            report(builder);
        }
        PsiClass member = PsiUtil.resolveClassInClassTypeOnly(selectorType);
        if (member != null && !PsiUtil.isAccessible(member.getProject(), member, selector, null)) {
            report(error(selector, JavaCompilationErrorLocalize.typeInaccessible(HighlightUtil.formatClass(member))));
        }
    }

    private static void registerFixesOnInvalidSelector(HighlightInfo.Builder builder, PsiExpression selector) {
        QuickFixFactory factory = QuickFixFactory.getInstance();
        if (selector.getParent() instanceof PsiSwitchStatement switchStatement) {
            builder.registerFix(factory.createConvertSwitchToIfIntention(switchStatement));
        }
        PsiType selectorType = selector.getType();
        if (PsiTypes.longType().equals(selectorType) ||
            PsiTypes.floatType().equals(selectorType) ||
            PsiTypes.doubleType().equals(selectorType)) {
            builder.registerFix(factory.createAddTypeCastFix(PsiTypes.intType(), selector));
            builder.registerFix(factory.createWrapWithAdapterFix(PsiTypes.intType(), selector));
        }
    }

    @RequiredReadAction
    private void checkLabelSelectorCompatibility(PsiSwitchBlock block) {
        PsiCodeBlock body = block.getBody();
        if (body == null) {
            return;
        }
        PsiExpression selector = block.getExpression();
        if (selector == null) {
            return;
        }
        PsiType selectorType = selector.getType();
        if (selectorType == null) {
            return;
        }
        boolean patterns = isApplicable(JavaFeature.PATTERNS_IN_SWITCH);

        for (PsiStatement st : body.getStatements()) {
            if (!(st instanceof PsiSwitchLabelStatementBase labelStatement)) {
                continue;
            }
            if (labelStatement.isDefaultCase()) {
                continue;
            }
            PsiCaseLabelElementList labelElementList = labelStatement.getCaseLabelElementList();
            if (labelElementList == null) {
                continue;
            }
            for (PsiCaseLabelElement label : labelElementList.getElements()) {
                if (!(label instanceof PsiParenthesizedExpression) && ExpressionUtil.isNullLiteral(label)) {
                    if (selectorType instanceof PsiPrimitiveType && !PsiTypes.nullType().equals(selectorType)) {
                        report(error(
                            label,
                            JavaCompilationErrorLocalize.switchNullTypeIncompatible(JavaHighlightUtil.formatType(selectorType))
                        ));
                    }
                    continue;
                }
                if (label instanceof PsiExpression expr) {
                    if (selectorType.equals(PsiTypes.nullType())) {
                        reportIncompatibleType(selectorType, expr.getType(), expr);
                        continue;
                    }
                    if (label instanceof PsiReferenceExpression ref) {
                        String enumConstName = evaluateEnumConstantName(ref);
                        if (enumConstName != null) {
                            if (!isApplicable(JavaFeature.ENUM_QUALIFIED_NAME_IN_SWITCH) && ref.getQualifier() != null) {
                                report(error(ref, JavaCompilationErrorLocalize.switchLabelQualifiedEnum())
                                    .registerFix(QuickFixFactory.getInstance().createDeleteFix(
                                        ref.getQualifier(),
                                        JavaErrorLocalize.qualifiedEnumConstantInSwitchRemoveFix()
                                    )));
                            }
                            continue;
                        }
                    }
                    HighlightInfo.Builder assignability = HighlightUtil.checkAssignability(selectorType, expr.getType(), expr, expr);
                    if (assignability != null) {
                        report(assignability);
                        continue;
                    }
                }
                if (patterns) {
                    checkLabelAndSelectorCompatibilityPattern(label, selectorType);
                }
                else {
                    checkLabelAndSelectorCompatibility(label, labelElementList, selectorType);
                }
            }
        }
    }

    @RequiredReadAction
    static @Nullable String evaluateEnumConstantName(PsiReferenceExpression expr) {
        return expr.resolve() instanceof PsiEnumConstant enumConstant ? enumConstant.getName() : null;
    }

    private static @Nullable Object evaluateConstant(PsiCaseLabelElement constant) {
        return JavaPsiFacade.getInstance(constant.getProject()).getConstantEvaluationHelper().computeConstantExpression(constant, false);
    }

    @RequiredReadAction
    private void checkLabelAndSelectorCompatibility(
        PsiCaseLabelElement label,
        PsiCaseLabelElementList labelElementList,
        PsiType selectorType
    ) {
        if (label instanceof PsiExpression expr) {
            Object value = null;
            if (expr instanceof PsiReferenceExpression ref) {
                String enumConstName = evaluateEnumConstantName(ref);
                if (enumConstName != null) {
                    value = enumConstName;
                }
            }
            if (value == null) {
                value = ConstantExpressionUtil.computeCastTo(expr, selectorType);
            }
            if (value == null) {
                report(error(expr, JavaCompilationErrorLocalize.switchLabelConstantExpected()));
            }
        }
        else if (label instanceof PsiDefaultCaseLabelElement defaultElement && labelElementList.getElementCount() == 1) {
            // If default is not the only case in the label, insufficient language level will be reported
            // See JavaErrorVisitor#visitDefaultCaseLabelElement
            report(error(defaultElement, JavaCompilationErrorLocalize.switchDefaultLabelContainsCase()));
        }
        else if (label instanceof PsiPattern) {
            // Ignore patterns. If they appear here, insufficient language level will be reported
        }
    }

    @RequiredReadAction
    private void checkLabelAndSelectorCompatibilityPattern(PsiCaseLabelElement label, PsiType selectorType) {
        if (label instanceof PsiDefaultCaseLabelElement) {
            return;
        }
        if (label instanceof PsiExpression expr) {
            Object constValue = evaluateConstant(expr);
            if (constValue == null) {
                report(error(expr, JavaCompilationErrorLocalize.switchLabelConstantExpected()));
                return;
            }
            JavaPsiSwitchUtil.SelectorKind kind = JavaPsiSwitchUtil.getSwitchSelectorKind(selectorType);
            if (kind.getFeature() == JavaFeature.PRIMITIVE_TYPES_IN_PATTERNS) {
                if ((kind == JavaPsiSwitchUtil.SelectorKind.LONG && !(constValue instanceof Long)) ||
                    (kind == JavaPsiSwitchUtil.SelectorKind.DOUBLE && !(constValue instanceof Double)) ||
                    (kind == JavaPsiSwitchUtil.SelectorKind.FLOAT && !(constValue instanceof Float)) ||
                    (kind == JavaPsiSwitchUtil.SelectorKind.BOOLEAN && !(constValue instanceof Boolean))) {
                    PsiType unboxedType = PsiPrimitiveType.getOptionallyUnboxedType(selectorType);
                    if (unboxedType != null) {
                        reportIncompatibleType(unboxedType, expr.getType(), expr);
                    }
                }
                return;
            }
            if (ConstantExpressionUtil.computeCastTo(constValue, selectorType) == null) {
                reportIncompatibleType(selectorType, expr.getType(), expr);
                return;
            }
            if (kind == JavaPsiSwitchUtil.SelectorKind.INT || kind == JavaPsiSwitchUtil.SelectorKind.STRING) {
                return;
            }
            report(error(expr, JavaCompilationErrorLocalize.switchLabelPatternExpected(JavaHighlightUtil.formatType(selectorType))));
            return;
        }
        else if (label instanceof PsiPattern) {
            PsiPattern elementToReport = JavaPsiPatternUtil.getTypedPattern(label);
            if (elementToReport == null) {
                return;
            }
            PsiTypeElement typeElement = JavaPsiPatternUtil.getPatternTypeElement(elementToReport);
            if (typeElement == null) {
                return;
            }
            PsiType patternType = typeElement.getType();
            boolean primitivesAllowed = isApplicable(JavaFeature.PRIMITIVE_TYPES_IN_PATTERNS);
            if (!(patternType instanceof PsiClassType) && !(patternType instanceof PsiArrayType) && !primitivesAllowed) {
                if (patternType instanceof PsiPrimitiveType) {
                    checkFeature(elementToReport, JavaFeature.PRIMITIVE_TYPES_IN_PATTERNS);
                    return;
                }
                report(error(elementToReport, JavaCompilationErrorLocalize.patternExpectedClassOrArrayType()));
                return;
            }
            if ((!ContainerUtil.and(
                JavaPsiPatternUtil.deconstructSelectorType(selectorType),
                type -> TypeConversionUtil.areTypesConvertible(type, patternType)
            ) ||
                // 14.30.3 A type pattern that declares a pattern variable of a reference type U is
                // applicable at another reference type T if T is checkcast convertible to U (JEP 440-441).
                // There is no rule that says that a reference type applies to a primitive type
                (selectorType instanceof PsiPrimitiveType &&
                    //from JEP 455 it is allowed
                    isApplicable(JavaFeature.PATTERN_GUARDS_AND_RECORD_PATTERNS)) && !primitivesAllowed) &&
                //null type is applicable to any class type
                !selectorType.equals(PsiTypes.nullType())) {
                if (selectorType instanceof PsiPrimitiveType && !primitivesAllowed) {
                    checkFeature(elementToReport, JavaFeature.PRIMITIVE_TYPES_IN_PATTERNS);
                }
                else {
                    reportIncompatibleType(selectorType, patternType, elementToReport);
                }
                return;
            }
            HighlightInfo.Builder unchecked = PatternChecker.checkUncheckedPatternConversion(elementToReport);
            if (unchecked != null) {
                report(unchecked);
            }
            PsiDeconstructionPattern deconstructionPattern = JavaPsiPatternUtil.findDeconstructionPattern(elementToReport);
            PatternChecker.checkDeconstructionErrors(deconstructionPattern, myFile, this::report);
            return;
        }
        report(error(label, JavaCompilationErrorLocalize.switchLabelUnexpected()));
    }

    @RequiredReadAction
    private void checkDuplicates(PsiSwitchBlock block) {
        for (Map.Entry<Object, Collection<PsiElement>> entry : JavaPsiSwitchUtil.getValuesAndLabels(block).entrySet()) {
            if (entry.getValue().size() <= 1) {
                continue;
            }
            Object duplicateKey = entry.getKey();
            for (PsiElement duplicateElement : entry.getValue()) {
                report(error(duplicateElement, duplicateLabelMessage(duplicateElement, duplicateKey)));
            }
        }
    }

    private static LocalizeValue duplicateLabelMessage(PsiElement label, Object value) {
        if (value instanceof JavaPsiSwitchUtil.SwitchSpecialValue specialValue) {
            return switch (specialValue) {
                case UNCONDITIONAL_PATTERN -> JavaCompilationErrorLocalize.switchLabelDuplicateUnconditionalPattern();
                case DEFAULT_VALUE -> JavaCompilationErrorLocalize.switchLabelDuplicateDefault();
                case NULL_VALUE -> JavaCompilationErrorLocalize.switchLabelDuplicate(PsiKeyword.NULL);
            };
        }
        else if (value instanceof PsiEnumConstant constant) {
            return JavaCompilationErrorLocalize.switchLabelDuplicate(constant.getName());
        }
        else if (label instanceof PsiLiteralExpression literalExpression) {
            return JavaCompilationErrorLocalize.switchLabelDuplicate(literalExpression.getValue());
        }
        else {
            return JavaCompilationErrorLocalize.switchLabelDuplicate(value);
        }
    }

    @RequiredReadAction
    private void checkFallthroughLegality(PsiSwitchBlock block) {
        if (!isApplicable(JavaFeature.PATTERNS_IN_SWITCH)) {
            return;
        }
        PsiCodeBlock body = block.getBody();
        if (body == null) {
            return;
        }
        List<List<PsiSwitchLabelStatementBase>> elementsToCheckFallThroughLegality = new SmartList<>();
        int switchBlockGroupCounter = 0;
        for (PsiStatement st : body.getStatements()) {
            if (!(st instanceof PsiSwitchLabelStatementBase labelStatement)) {
                continue;
            }
            List<PsiSwitchLabelStatementBase> switchLabels;
            if (switchBlockGroupCounter < elementsToCheckFallThroughLegality.size()) {
                switchLabels = elementsToCheckFallThroughLegality.get(switchBlockGroupCounter);
            }
            else {
                switchLabels = new SmartList<>();
                elementsToCheckFallThroughLegality.add(switchLabels);
            }
            switchLabels.add(labelStatement);
            if (!(PsiTreeUtil.skipWhitespacesAndCommentsForward(labelStatement) instanceof PsiSwitchLabelStatement)) {
                switchBlockGroupCounter++;
            }
        }
        Set<PsiElement> alreadyFallThroughElements = new HashSet<>();
        checkFallThroughFromPatternWithSeveralLabels(elementsToCheckFallThroughLegality, alreadyFallThroughElements);
        checkFallThroughToPatternPrecedingCompleteNormally(elementsToCheckFallThroughLegality, alreadyFallThroughElements);
    }

    @RequiredReadAction
    private void checkFallThroughFromPatternWithSeveralLabels(
        List<? extends List<PsiSwitchLabelStatementBase>> switchBlockGroup,
        Set<? super PsiElement> alreadyFallThroughElements
    ) {
        if (switchBlockGroup.isEmpty()) {
            return;
        }
        for (List<PsiSwitchLabelStatementBase> switchLabel : switchBlockGroup) {
            for (PsiSwitchLabelStatementBase switchLabelElement : switchLabel) {
                PsiCaseLabelElementList labelElementList = switchLabelElement.getCaseLabelElementList();
                if (labelElementList == null || labelElementList.getElementCount() == 0) {
                    continue;
                }
                if (!checkCaseLabelCombination(labelElementList)) {
                    PsiCaseLabelElement[] elements = labelElementList.getElements();
                    final PsiCaseLabelElement first = elements[0];
                    if (JavaPsiPatternUtil.containsNamedPatternVariable(first)) {
                        PsiElement nextNotLabel = PsiTreeUtil.skipSiblingsForward(
                            switchLabelElement,
                            PsiWhiteSpace.class,
                            PsiComment.class,
                            PsiSwitchLabelStatement.class
                        );
                        //there is no statement, it is allowed to go through (14.11.1 JEP 440-441)
                        if (!(nextNotLabel instanceof PsiStatement)) {
                            continue;
                        }
                        if (PsiTreeUtil.skipWhitespacesAndCommentsForward(switchLabelElement) instanceof PsiSwitchLabelStatement ||
                            PsiTreeUtil.skipWhitespacesAndCommentsBackward(switchLabelElement) instanceof PsiSwitchLabelStatement) {
                            alreadyFallThroughElements.add(first);
                            report(error(first, JavaCompilationErrorLocalize.switchMultipleLabelsWithPatternVariables()));
                        }
                    }
                }
            }
        }
    }

    @RequiredReadAction
    private boolean checkCaseLabelCombination(PsiCaseLabelElementList labelElementList) {
        PsiCaseLabelElement[] elements = labelElementList.getElements();
        PsiCaseLabelElement firstElement = elements[0];
        if (elements.length == 1) {
            if (firstElement instanceof PsiDefaultCaseLabelElement defaultLabel) {
                report(error(defaultLabel, JavaCompilationErrorLocalize.switchDefaultLabelContainsCase()));
                return true;
            }
            return false;
        }
        if (elements.length == 2) {
            if (firstElement instanceof PsiDefaultCaseLabelElement defaultLabel &&
                elements[1] instanceof PsiExpression expr && ExpressionUtil.isNullLiteral(expr)) {
                report(error(defaultLabel, JavaCompilationErrorLocalize.switchDefaultNullOrder()));
                return true;
            }
            if (firstElement instanceof PsiExpression expr && ExpressionUtil.isNullLiteral(expr) &&
                elements[1] instanceof PsiDefaultCaseLabelElement) {
                return false;
            }
        }

        boolean unnamedAllowed = isApplicable(JavaFeature.UNNAMED_PATTERNS_AND_VARIABLES);
        boolean reported = false;
        for (PsiCaseLabelElement element : elements) {
            if (element instanceof PsiDefaultCaseLabelElement defaultLabel) {
                report(error(defaultLabel, JavaCompilationErrorLocalize.switchDefaultLabelNotAllowed()));
                reported = true;
            }
            else if (element instanceof PsiExpression expr && ExpressionUtil.isNullLiteral(expr)) {
                report(error(expr, JavaCompilationErrorLocalize.switchNullLabelNotAllowed()));
                reported = true;
            }
            else if (element instanceof PsiPattern pattern && firstElement instanceof PsiExpression) {
                LocalizeValue message = unnamedAllowed
                    ? JavaCompilationErrorLocalize.switchLabelCombinationConstantsAndPatternsUnnamed()
                    : JavaCompilationErrorLocalize.switchLabelCombinationConstantsAndPatterns();
                report(error(pattern, message));
                reported = true;
            }
        }
        if (reported) {
            return true;
        }

        if (firstElement instanceof PsiPattern) {
            PsiCaseLabelElement nonPattern = ContainerUtil.find(elements, e -> !(e instanceof PsiPattern));
            if (nonPattern != null) {
                LocalizeValue message = unnamedAllowed
                    ? JavaCompilationErrorLocalize.switchLabelCombinationConstantsAndPatternsUnnamed()
                    : JavaCompilationErrorLocalize.switchLabelCombinationConstantsAndPatterns();
                report(error(nonPattern, message));
                return true;
            }
            if (!unnamedAllowed) {
                report(error(elements[1], JavaCompilationErrorLocalize.switchLabelMultiplePatterns()));
                return true;
            }
            PsiCaseLabelElement patternVarElement = ContainerUtil.find(elements, JavaPsiPatternUtil::containsNamedPatternVariable);
            if (patternVarElement != null) {
                report(error(patternVarElement, JavaCompilationErrorLocalize.switchLabelMultiplePatternsUnnamed()));
                return true;
            }
        }
        return false;
    }

    @RequiredReadAction
    private void checkFallThroughToPatternPrecedingCompleteNormally(
        List<? extends List<? extends PsiSwitchLabelStatementBase>> switchBlockGroup,
        Set<PsiElement> alreadyFallThroughElements
    ) {
        for (int i = 1; i < switchBlockGroup.size(); i++) {
            List<? extends PsiSwitchLabelStatementBase> switchLabels = switchBlockGroup.get(i);
            PsiSwitchLabelStatementBase firstSwitchLabelInGroup = switchLabels.get(0);
            for (PsiSwitchLabelStatementBase switchLabel : switchLabels) {
                if (!(switchLabel instanceof PsiSwitchLabelStatement)) {
                    return;
                }
                PsiCaseLabelElementList labelElementList = switchLabel.getCaseLabelElementList();
                if (labelElementList == null) {
                    continue;
                }
                List<PsiCaseLabelElement> patternElements = ContainerUtil.filter(
                    labelElementList.getElements(),
                    labelElement -> JavaPsiPatternUtil.containsNamedPatternVariable(labelElement)
                );
                if (patternElements.isEmpty()) {
                    continue;
                }
                PsiStatement prevStatement = PsiTreeUtil.getPrevSiblingOfType(firstSwitchLabelInGroup, PsiStatement.class);
                if (prevStatement == null) {
                    continue;
                }
                ControlFlow flow = getControlFlow(prevStatement);
                if (flow != null && ControlFlowUtil.canCompleteNormally(flow, 0, flow.getSize())) {
                    List<PsiCaseLabelElement> elements =
                        ContainerUtil.filter(patternElements, patternElement -> !alreadyFallThroughElements.contains(patternElement));
                    for (PsiCaseLabelElement patternElement : elements) {
                        report(error(patternElement, JavaCompilationErrorLocalize.switchFallthroughToPattern()));
                    }
                }
            }
        }
    }

    private static @Nullable ControlFlow getControlFlow(PsiElement context) {
        LocalsOrMyInstanceFieldsControlFlowPolicy policy = LocalsOrMyInstanceFieldsControlFlowPolicy.getInstance();
        try {
            return ControlFlowFactory.getControlFlow(context, policy, ControlFlowOptions.create(true, true, true));
        }
        catch (AnalysisCanceledException e) {
            return null;
        }
    }

    @RequiredReadAction
    private void checkDominance(PsiSwitchBlock block) {
        Map<PsiCaseLabelElement, PsiElement> dominatedLabels = JavaPsiSwitchUtil.findDominatedLabels(block);
        for (Map.Entry<PsiCaseLabelElement, PsiElement> entry : dominatedLabels.entrySet()) {
            PsiCaseLabelElement overWhom = entry.getKey();
            PsiElement who = entry.getValue();
            report(error(overWhom, JavaCompilationErrorLocalize.switchDominanceViolation(who.getText())));
        }
    }

    @RequiredReadAction
    private void checkNoDefaultBranchAllowed(PsiSwitchBlock block) {
        if (!isApplicable(JavaFeature.PATTERNS_IN_SWITCH)) {
            return;
        }
        //T is an intersection type T1& ... &Tn, and P covers Ti, for one of the type Ti (1≤i≤n)
        PsiCaseLabelElement elementCoversType = JavaPsiSwitchUtil.getUnconditionalPatternLabel(block);
        PsiElement defaultElement = JavaPsiSwitchUtil.findDefaultElement(block);
        if (defaultElement != null && elementCoversType != null) {
            report(error(defaultElement.getFirstChild(), JavaCompilationErrorLocalize.switchUnconditionalPatternAndDefault()));
            report(error(elementCoversType, JavaCompilationErrorLocalize.switchUnconditionalPatternAndDefault()));
            return;
        }
        //default (or unconditional), TRUE and FALSE cannot be together
        if ((defaultElement != null || elementCoversType != null) &&
            JavaPsiSwitchUtil.isBooleanSwitchWithTrueAndFalse(block)) {
            if (defaultElement != null) {
                report(error(defaultElement.getFirstChild(), JavaCompilationErrorLocalize.switchDefaultAndBoolean()));
            }
            if (elementCoversType != null) {
                report(error(elementCoversType, JavaCompilationErrorLocalize.switchUnconditionalPatternAndBoolean()));
            }
        }
    }

    @RequiredReadAction
    void checkExhaustiveness(PsiSwitchBlock block) {
        PsiCodeBlock body = block.getBody();
        if (body == null) {
            return;
        }

        if (!ExpressionUtil.isEnhancedSwitch(block)) {
            return;
        }
        if (JavaPsiSwitchUtil.getUnconditionalPatternLabel(block) != null) {
            return;
        }
        if (JavaPsiSwitchUtil.findDefaultElement(block) != null) {
            return;
        }
        if (!hasExhaustivenessError(block)) {
            return;
        }

        boolean hasAnyCaseLabels = JavaPsiSwitchUtil.hasAnyCaseLabels(block);
        LocalizeValue subject = JavaElementKind.fromElement(block).subject();
        LocalizeValue message = hasAnyCaseLabels
            ? JavaCompilationErrorLocalize.switchIncomplete(subject)
            : JavaCompilationErrorLocalize.switchEmpty(subject);
        PsiExpression selector = block.getExpression();
        PsiElement anchor = selector != null ? selector : block.getFirstChild();
        report(error(anchor, message)
            .registerFix(QuickFixFactory.getInstance().createAddSwitchDefaultFix(block, LocalizeValue.empty())));
    }

    private boolean isApplicable(JavaFeature feature) {
        return feature.isSufficient(myLanguageLevel);
    }

    @RequiredReadAction
    private void checkFeature(PsiElement element, JavaFeature feature) {
        HighlightInfo.Builder builder = HighlightUtil.checkFeature(element, feature, myLanguageLevel, myFile);
        if (builder != null) {
            report(builder);
        }
    }

    @RequiredReadAction
    private void reportIncompatibleType(PsiType lType, @Nullable PsiType rType, PsiElement elementToHighlight) {
        if (rType instanceof PsiLambdaParameterType || lType instanceof PsiLambdaParameterType) {
            // Do not report an incompatible type if the lambda parameter type is not known;
            // this problem is induced by another problem, which is more useful to report
            return;
        }
        report(HighlightUtil.createIncompatibleTypeHighlightInfo(lType, rType, elementToHighlight.getTextRange(), 0));
    }

    private boolean hasErrorResults() {
        return myReported || myHasErrorResults.getAsBoolean();
    }

    private void report(HighlightInfo.Builder builder) {
        myReported = true;
        mySink.accept(builder);
    }

    private static HighlightInfo.Builder error(PsiElement element, LocalizeValue message) {
        return error(element.getTextRange(), message);
    }

    private static HighlightInfo.Builder error(TextRange range, LocalizeValue message) {
        return HighlightInfo.newHighlightInfo(HighlightInfoType.ERROR).range(range).descriptionAndTooltip(message);
    }
}
