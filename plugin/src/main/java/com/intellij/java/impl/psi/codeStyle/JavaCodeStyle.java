/*
 * Copyright 2013-2026 consulo.io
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
package com.intellij.java.impl.psi.codeStyle;

import com.intellij.java.language.JavaLanguage;
import consulo.annotation.access.RequiredReadAction;
import consulo.java.localize.JavaCodeStyleLocalize;
import consulo.language.codeStyle.CodeStyle;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.PackageEntryTable;
import consulo.language.codeStyle.WrapType;
import consulo.language.codeStyle.property.CodeStyleChoice;
import consulo.language.codeStyle.property.CodeStyleChoices;
import consulo.language.codeStyle.property.CodeStylePageType;
import consulo.language.codeStyle.property.CodeStyleProperty;
import consulo.language.codeStyle.property.CodeStylePropertyGroup;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.codeStyle.property.StandardCodeStyle;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import org.jdom.Element;

import java.util.ArrayList;
import java.util.List;

/**
 * The options of the code style only Java has. The names in {@code .editorconfig} are the ones of IntelliJ IDEA.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
public final class JavaCodeStyle {
    /**
     * Where a class is named in full in Javadoc.
     */
    public enum JavadocClassNames {
        IF_NOT_IMPORTED,
        ALWAYS,
        NEVER
    }

    public static final CodeStylePropertyGroup GROUP = CodeStylePropertyGroup.create("JavaCodeStyleSettings");

    public static final CodeStylePageType IMPORTS = new CodeStylePageType("java.imports", JavaCodeStyleLocalize.pageImports());

    public static final CodeStylePageType JAVADOC = new CodeStylePageType("java.javadoc", JavaCodeStyleLocalize.pageJavadoc());

    private static final List<CodeStyleChoice<JavadocClassNames>> CLASS_NAMES_CHOICES = List.of(
        new CodeStyleChoice<>(JavadocClassNames.IF_NOT_IMPORTED, "1", JavaCodeStyleLocalize.classNamesIfNotImported(), List.of()),
        new CodeStyleChoice<>(JavadocClassNames.ALWAYS, "2", JavaCodeStyleLocalize.classNamesAlways(), List.of()),
        new CodeStyleChoice<>(JavadocClassNames.NEVER, "3", JavaCodeStyleLocalize.classNamesNever(), List.of())
    );

    public static final CodeStyleProperty<String> FIELD_NAME_PREFIX = GROUP.string("FIELD_NAME_PREFIX")
        .title(JavaCodeStyleLocalize.optionFieldNamePrefix())
        .section(JavaCodeStyleLocalize.sectionNaming())
        .build();

    public static final CodeStyleProperty<String> FIELD_NAME_SUFFIX = GROUP.string("FIELD_NAME_SUFFIX")
        .title(JavaCodeStyleLocalize.optionFieldNameSuffix())
        .section(JavaCodeStyleLocalize.sectionNaming())
        .build();

    public static final CodeStyleProperty<String> STATIC_FIELD_NAME_PREFIX = GROUP.string("STATIC_FIELD_NAME_PREFIX")
        .title(JavaCodeStyleLocalize.optionStaticFieldNamePrefix())
        .section(JavaCodeStyleLocalize.sectionNaming())
        .build();

    public static final CodeStyleProperty<String> STATIC_FIELD_NAME_SUFFIX = GROUP.string("STATIC_FIELD_NAME_SUFFIX")
        .title(JavaCodeStyleLocalize.optionStaticFieldNameSuffix())
        .section(JavaCodeStyleLocalize.sectionNaming())
        .build();

    public static final CodeStyleProperty<String> PARAMETER_NAME_PREFIX = GROUP.string("PARAMETER_NAME_PREFIX")
        .title(JavaCodeStyleLocalize.optionParameterNamePrefix())
        .section(JavaCodeStyleLocalize.sectionNaming())
        .build();

    public static final CodeStyleProperty<String> PARAMETER_NAME_SUFFIX = GROUP.string("PARAMETER_NAME_SUFFIX")
        .title(JavaCodeStyleLocalize.optionParameterNameSuffix())
        .section(JavaCodeStyleLocalize.sectionNaming())
        .build();

    public static final CodeStyleProperty<String> LOCAL_VARIABLE_NAME_PREFIX = GROUP.string("LOCAL_VARIABLE_NAME_PREFIX")
        .title(JavaCodeStyleLocalize.optionLocalVariableNamePrefix())
        .section(JavaCodeStyleLocalize.sectionNaming())
        .build();

    public static final CodeStyleProperty<String> LOCAL_VARIABLE_NAME_SUFFIX = GROUP.string("LOCAL_VARIABLE_NAME_SUFFIX")
        .title(JavaCodeStyleLocalize.optionLocalVariableNameSuffix())
        .section(JavaCodeStyleLocalize.sectionNaming())
        .build();

    public static final CodeStyleProperty<String> SUBCLASS_NAME_PREFIX = GROUP.string("SUBCLASS_NAME_PREFIX")
        .title(JavaCodeStyleLocalize.optionSubclassNamePrefix())
        .section(JavaCodeStyleLocalize.sectionNaming())
        .build();

    public static final CodeStyleProperty<String> SUBCLASS_NAME_SUFFIX = GROUP.string("SUBCLASS_NAME_SUFFIX")
        .title(JavaCodeStyleLocalize.optionSubclassNameSuffix())
        .section(JavaCodeStyleLocalize.sectionNaming())
        .defaultValue("Impl")
        .build();

    public static final CodeStyleProperty<String> TEST_NAME_PREFIX = GROUP.string("TEST_NAME_PREFIX")
        .title(JavaCodeStyleLocalize.optionTestNamePrefix())
        .section(JavaCodeStyleLocalize.sectionNaming())
        .build();

    public static final CodeStyleProperty<String> TEST_NAME_SUFFIX = GROUP.string("TEST_NAME_SUFFIX")
        .title(JavaCodeStyleLocalize.optionTestNameSuffix())
        .section(JavaCodeStyleLocalize.sectionNaming())
        .defaultValue("Test")
        .build();

    public static final CodeStyleProperty<Boolean> PREFER_LONGER_NAMES = GROUP.bool("PREFER_LONGER_NAMES")
        .title(JavaCodeStyleLocalize.optionPreferLongerNames())
        .section(JavaCodeStyleLocalize.sectionNaming())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> GENERATE_FINAL_LOCALS = GROUP.bool("GENERATE_FINAL_LOCALS")
        .title(JavaCodeStyleLocalize.optionGenerateFinalLocals())
        .section(JavaCodeStyleLocalize.sectionFinal())
        .build();

    public static final CodeStyleProperty<Boolean> GENERATE_FINAL_PARAMETERS = GROUP.bool("GENERATE_FINAL_PARAMETERS")
        .title(JavaCodeStyleLocalize.optionGenerateFinalParameters())
        .section(JavaCodeStyleLocalize.sectionFinal())
        .build();

    public static final CodeStyleProperty<String> VISIBILITY = GROUP.string("VISIBILITY")
        .defaultValue("public")
        .build();

    public static final CodeStyleProperty<Boolean> USE_EXTERNAL_ANNOTATIONS = GROUP.bool("USE_EXTERNAL_ANNOTATIONS")
        .title(JavaCodeStyleLocalize.optionUseExternalAnnotations())
        .section(JavaCodeStyleLocalize.sectionGenerated())
        .build();

    public static final CodeStyleProperty<Boolean> GENERATE_USE_TYPE_ANNOTATION_BEFORE_TYPE =
        GROUP.bool("GENERATE_USE_TYPE_ANNOTATION_BEFORE_TYPE")
            .title(JavaCodeStyleLocalize.optionGenerateUseTypeAnnotationBeforeType())
            .section(JavaCodeStyleLocalize.sectionGenerated())
            .defaultValue(true)
            .build();

    public static final CodeStyleProperty<Boolean> INSERT_OVERRIDE_ANNOTATION = GROUP.bool("INSERT_OVERRIDE_ANNOTATION")
        .title(JavaCodeStyleLocalize.optionInsertOverrideAnnotation())
        .section(JavaCodeStyleLocalize.sectionGenerated())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> REPEAT_SYNCHRONIZED = GROUP.bool("REPEAT_SYNCHRONIZED")
        .title(JavaCodeStyleLocalize.optionRepeatSynchronized())
        .section(JavaCodeStyleLocalize.sectionGenerated())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<List<String>> REPEAT_ANNOTATIONS = list("REPEAT_ANNOTATIONS")
        .title(JavaCodeStyleLocalize.optionRepeatAnnotations())
        .section(JavaCodeStyleLocalize.sectionGenerated())
        .oldXml(element -> readItems(element, "ANNO"))
        .build();

    public static final CodeStyleProperty<Boolean> REPLACE_INSTANCEOF_AND_CAST = GROUP.bool("REPLACE_INSTANCEOF_AND_CAST")
        .title(JavaCodeStyleLocalize.optionReplaceInstanceofAndCast())
        .section(JavaCodeStyleLocalize.sectionLambda())
        .build();

    public static final CodeStyleProperty<Boolean> REPLACE_NULL_CHECK = GROUP.bool("REPLACE_NULL_CHECK")
        .title(JavaCodeStyleLocalize.optionReplaceNullCheck())
        .section(JavaCodeStyleLocalize.sectionLambda())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> REPLACE_SUM = GROUP.bool("REPLACE_SUM")
        .title(JavaCodeStyleLocalize.optionReplaceSum())
        .section(JavaCodeStyleLocalize.sectionLambda())
        .defaultValue(true)
        .externalName("replace_sum_lambda_with_method_ref")
        .build();

    public static final CodeStyleProperty<Boolean> SPACES_WITHIN_ANGLE_BRACKETS = GROUP.bool("SPACES_WITHIN_ANGLE_BRACKETS")
        .title(JavaCodeStyleLocalize.optionSpacesWithinAngleBrackets())
        .section(StandardCodeStyle.SPACE_WITHIN_PARENTHESES.getSection())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_AFTER_CLOSING_ANGLE_BRACKET_IN_TYPE_ARGUMENT =
        GROUP.bool("SPACE_AFTER_CLOSING_ANGLE_BRACKET_IN_TYPE_ARGUMENT")
            .title(JavaCodeStyleLocalize.optionSpaceAfterClosingAngleBracketInTypeArgument())
            .section(JavaCodeStyleLocalize.sectionTypeArguments())
            .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_OPENING_ANGLE_BRACKET_IN_TYPE_PARAMETER =
        GROUP.bool("SPACE_BEFORE_OPENING_ANGLE_BRACKET_IN_TYPE_PARAMETER")
            .title(JavaCodeStyleLocalize.optionSpaceBeforeOpeningAngleBracketInTypeParameter())
            .section(JavaCodeStyleLocalize.sectionTypeParameters())
            .build();

    public static final CodeStyleProperty<Boolean> SPACE_AROUND_TYPE_BOUNDS_IN_TYPE_PARAMETERS =
        GROUP.bool("SPACE_AROUND_TYPE_BOUNDS_IN_TYPE_PARAMETERS")
            .title(JavaCodeStyleLocalize.optionSpaceAroundTypeBoundsInTypeParameters())
            .section(JavaCodeStyleLocalize.sectionTypeParameters())
            .defaultValue(true)
            .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_COLON_IN_FOREACH = GROUP.bool("SPACE_BEFORE_COLON_IN_FOREACH")
        .title(JavaCodeStyleLocalize.optionSpaceBeforeColonInForeach())
        .section(StandardCodeStyle.SPACE_BEFORE_COMMA.getSection())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_INSIDE_ONE_LINE_ENUM_BRACES = GROUP.bool("SPACE_INSIDE_ONE_LINE_ENUM_BRACES")
        .title(JavaCodeStyleLocalize.optionSpaceInsideOneLineEnumBraces())
        .section(StandardCodeStyle.SPACE_BEFORE_COMMA.getSection())
        .build();

    public static final CodeStyleProperty<Boolean> STRIP_WHITESPACE_FROM_BLANK_LINES_IN_TEXT_BLOCKS =
        GROUP.bool("STRIP_WHITESPACE_FROM_BLANK_LINES_IN_TEXT_BLOCKS")
            .title(JavaCodeStyleLocalize.optionStripWhitespaceFromBlankLinesInTextBlocks())
            .section(StandardCodeStyle.SPACE_BEFORE_COMMA.getSection())
            .build();

    /**
     * {@link StandardCodeStyle#SPACE_WITHIN_BRACES} is about empty blocks too, this one leaves them alone.
     */
    public static final CodeStyleProperty<Boolean> SPACES_INSIDE_BLOCK_BRACES_WHEN_BODY_IS_PRESENT =
        GROUP.bool("SPACES_INSIDE_BLOCK_BRACES_WHEN_BODY_IS_PRESENT")
            .title(JavaCodeStyleLocalize.optionSpacesInsideBlockBracesWhenBodyIsPresent())
            .section(StandardCodeStyle.SPACE_WITHIN_PARENTHESES.getSection())
            .build();

    public static final CodeStyleProperty<Boolean> SPACE_AROUND_ANNOTATION_EQ = GROUP.bool("SPACE_AROUND_ANNOTATION_EQ")
        .title(JavaCodeStyleLocalize.optionSpaceAroundAnnotationEq())
        .section(StandardCodeStyle.SPACE_AROUND_ASSIGNMENT_OPERATORS.getSection())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_RECORD_HEADER = GROUP.bool("SPACE_WITHIN_RECORD_HEADER")
        .title(JavaCodeStyleLocalize.optionSpaceWithinRecordHeader())
        .section(StandardCodeStyle.SPACE_WITHIN_PARENTHESES.getSection())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_DECONSTRUCTION_LIST = GROUP.bool("SPACE_WITHIN_DECONSTRUCTION_LIST")
        .title(JavaCodeStyleLocalize.optionSpaceWithinDeconstructionList())
        .section(StandardCodeStyle.SPACE_WITHIN_PARENTHESES.getSection())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_DECONSTRUCTION_LIST = GROUP.bool("SPACE_BEFORE_DECONSTRUCTION_LIST")
        .title(JavaCodeStyleLocalize.optionSpaceBeforeDeconstructionList())
        .section(StandardCodeStyle.SPACE_BEFORE_METHOD_PARENTHESES.getSection())
        .build();

    public static final CodeStyleProperty<Integer> BLANK_LINES_AROUND_INITIALIZER = GROUP.integer("BLANK_LINES_AROUND_INITIALIZER", 0, 10)
        .title(JavaCodeStyleLocalize.optionBlankLinesAroundInitializer())
        .section(StandardCodeStyle.BLANK_LINES_AROUND_CLASS.getSection())
        .defaultValue(1)
        .build();

    /**
     * Settings of older versions know only the lines around any field, so they stay in effect until this one is set.
     */
    public static final CodeStyleProperty<Integer> BLANK_LINES_AROUND_FIELD_WITH_ANNOTATIONS =
        GROUP.integer("BLANK_LINES_AROUND_FIELD_WITH_ANNOTATIONS", 0, 10)
            .title(JavaCodeStyleLocalize.optionBlankLinesAroundFieldWithAnnotations())
            .section(StandardCodeStyle.BLANK_LINES_AROUND_CLASS.getSection())
            .inherits(StandardCodeStyle.BLANK_LINES_AROUND_FIELD)
            .build();

    public static final CodeStyleProperty<Integer> BLANK_LINES_BETWEEN_RECORD_COMPONENTS =
        GROUP.integer("BLANK_LINES_BETWEEN_RECORD_COMPONENTS", 0, 10)
            .title(JavaCodeStyleLocalize.optionBlankLinesBetweenRecordComponents())
            .section(StandardCodeStyle.BLANK_LINES_AROUND_CLASS.getSection())
            .build();

    public static final CodeStyleProperty<Integer> KEEP_BLANK_LINES_BETWEEN_PACKAGE_DECLARATION_AND_HEADER =
        GROUP.integer("KEEP_BLANK_LINES_BETWEEN_PACKAGE_DECLARATION_AND_HEADER", 0, 10)
            .title(JavaCodeStyleLocalize.optionKeepBlankLinesBetweenPackageDeclarationAndHeader())
            .section(StandardCodeStyle.KEEP_BLANK_LINES_IN_CODE.getSection())
            .defaultValue(2)
            .build();

    public static final CodeStyleProperty<Boolean> DO_NOT_WRAP_AFTER_SINGLE_ANNOTATION = GROUP.bool("DO_NOT_WRAP_AFTER_SINGLE_ANNOTATION")
        .title(JavaCodeStyleLocalize.optionDoNotWrapAfterSingleAnnotation())
        .section(StandardCodeStyle.FIELD_ANNOTATION_WRAP.getSection())
        .build();

    public static final CodeStyleProperty<Boolean> DO_NOT_WRAP_AFTER_SINGLE_ANNOTATION_IN_PARAMETER =
        GROUP.bool("DO_NOT_WRAP_AFTER_SINGLE_ANNOTATION_IN_PARAMETER")
            .title(JavaCodeStyleLocalize.optionDoNotWrapAfterSingleAnnotationInParameter())
            .section(StandardCodeStyle.PARAMETER_ANNOTATION_WRAP.getSection())
            .build();

    public static final CodeStyleProperty<WrapType> ANNOTATION_PARAMETER_WRAP =
        GROUP.choice("ANNOTATION_PARAMETER_WRAP", CodeStyleChoices.WRAP)
            .title(JavaCodeStyleLocalize.optionAnnotationParameterWrap())
            .section(JavaCodeStyleLocalize.sectionAnnotationParameters())
            .build();

    public static final CodeStyleProperty<Boolean> ALIGN_MULTILINE_ANNOTATION_PARAMETERS =
        GROUP.bool("ALIGN_MULTILINE_ANNOTATION_PARAMETERS")
            .title(JavaCodeStyleLocalize.optionAlignMultilineAnnotationParameters())
            .section(JavaCodeStyleLocalize.sectionAnnotationParameters())
            .build();

    public static final CodeStyleProperty<Boolean> NEW_LINE_AFTER_LPAREN_IN_ANNOTATION = GROUP.bool("NEW_LINE_AFTER_LPAREN_IN_ANNOTATION")
        .title(JavaCodeStyleLocalize.optionNewLineAfterLparenInAnnotation())
        .section(JavaCodeStyleLocalize.sectionAnnotationParameters())
        .build();

    public static final CodeStyleProperty<Boolean> RPAREN_ON_NEW_LINE_IN_ANNOTATION = GROUP.bool("RPAREN_ON_NEW_LINE_IN_ANNOTATION")
        .title(JavaCodeStyleLocalize.optionRparenOnNewLineInAnnotation())
        .section(JavaCodeStyleLocalize.sectionAnnotationParameters())
        .build();

    public static final CodeStyleProperty<WrapType> ENUM_FIELD_ANNOTATION_WRAP =
        GROUP.choice("ENUM_FIELD_ANNOTATION_WRAP", CodeStyleChoices.WRAP)
            .title(JavaCodeStyleLocalize.optionEnumFieldAnnotationWrap())
            .section(JavaCodeStyleLocalize.sectionEnumFieldAnnotations())
            .build();

    public static final CodeStyleProperty<WrapType> RECORD_COMPONENTS_WRAP = GROUP.choice("RECORD_COMPONENTS_WRAP", CodeStyleChoices.WRAP)
        .title(JavaCodeStyleLocalize.optionRecordComponentsWrap())
        .section(JavaCodeStyleLocalize.sectionRecordHeader())
        .defaultValue(WrapType.NORMAL)
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_MULTILINE_RECORDS = GROUP.bool("ALIGN_MULTILINE_RECORDS")
        .title(JavaCodeStyleLocalize.optionAlignMultilineRecords())
        .section(JavaCodeStyleLocalize.sectionRecordHeader())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> NEW_LINE_AFTER_LPAREN_IN_RECORD_HEADER =
        GROUP.bool("NEW_LINE_AFTER_LPAREN_IN_RECORD_HEADER")
            .title(JavaCodeStyleLocalize.optionNewLineAfterLparenInRecordHeader())
            .section(JavaCodeStyleLocalize.sectionRecordHeader())
            .build();

    public static final CodeStyleProperty<Boolean> RPAREN_ON_NEW_LINE_IN_RECORD_HEADER = GROUP.bool("RPAREN_ON_NEW_LINE_IN_RECORD_HEADER")
        .title(JavaCodeStyleLocalize.optionRparenOnNewLineInRecordHeader())
        .section(JavaCodeStyleLocalize.sectionRecordHeader())
        .build();

    public static final CodeStyleProperty<Boolean> ANNOTATION_NEW_LINE_IN_RECORD_COMPONENT =
        GROUP.bool("ANNOTATION_NEW_LINE_IN_RECORD_COMPONENT")
            .title(JavaCodeStyleLocalize.optionAnnotationNewLineInRecordComponent())
            .section(JavaCodeStyleLocalize.sectionRecordHeader())
            .build();

    public static final CodeStyleProperty<WrapType> DECONSTRUCTION_LIST_WRAP =
        GROUP.choice("DECONSTRUCTION_LIST_WRAP", CodeStyleChoices.WRAP)
            .title(JavaCodeStyleLocalize.optionDeconstructionListWrap())
            .section(JavaCodeStyleLocalize.sectionDeconstruction())
            .defaultValue(WrapType.NORMAL)
            .build();

    public static final CodeStyleProperty<Boolean> ALIGN_MULTILINE_DECONSTRUCTION_LIST_COMPONENTS =
        GROUP.bool("ALIGN_MULTILINE_DECONSTRUCTION_LIST_COMPONENTS")
            .title(JavaCodeStyleLocalize.optionAlignMultilineDeconstructionListComponents())
            .section(JavaCodeStyleLocalize.sectionDeconstruction())
            .defaultValue(true)
            .build();

    public static final CodeStyleProperty<Boolean> NEW_LINE_AFTER_LPAREN_IN_DECONSTRUCTION_PATTERN =
        GROUP.bool("NEW_LINE_AFTER_LPAREN_IN_DECONSTRUCTION_PATTERN")
            .title(JavaCodeStyleLocalize.optionNewLineAfterLparenInDeconstructionPattern())
            .section(JavaCodeStyleLocalize.sectionDeconstruction())
            .defaultValue(true)
            .build();

    public static final CodeStyleProperty<Boolean> RPAREN_ON_NEW_LINE_IN_DECONSTRUCTION_PATTERN =
        GROUP.bool("RPAREN_ON_NEW_LINE_IN_DECONSTRUCTION_PATTERN")
            .title(JavaCodeStyleLocalize.optionRparenOnNewLineInDeconstructionPattern())
            .section(JavaCodeStyleLocalize.sectionDeconstruction())
            .defaultValue(true)
            .build();

    public static final CodeStyleProperty<WrapType> MULTI_CATCH_TYPES_WRAP = GROUP.choice("MULTI_CATCH_TYPES_WRAP", CodeStyleChoices.WRAP)
        .title(JavaCodeStyleLocalize.optionMultiCatchTypesWrap())
        .section(JavaCodeStyleLocalize.sectionMultiCatch())
        .defaultValue(WrapType.NORMAL)
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_TYPES_IN_MULTI_CATCH = GROUP.bool("ALIGN_TYPES_IN_MULTI_CATCH")
        .title(JavaCodeStyleLocalize.optionAlignTypesInMultiCatch())
        .section(JavaCodeStyleLocalize.sectionMultiCatch())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<WrapType> SWITCH_EXPRESSIONS_WRAP = GROUP.choice("SWITCH_EXPRESSIONS_WRAP", CodeStyleChoices.WRAP)
        .title(JavaCodeStyleLocalize.optionSwitchExpressionsWrap())
        .section(JavaCodeStyleLocalize.sectionSwitchExpressions())
        .defaultValue(WrapType.NORMAL)
        .build();

    public static final CodeStyleProperty<Boolean> WRAP_SEMICOLON_AFTER_CALL_CHAIN = GROUP.bool("WRAP_SEMICOLON_AFTER_CALL_CHAIN")
        .title(JavaCodeStyleLocalize.optionWrapSemicolonAfterCallChain())
        .section(StandardCodeStyle.METHOD_CALL_CHAIN_WRAP.getSection())
        .build();

    public static final CodeStyleProperty<List<String>> BUILDER_METHODS = list("BUILDER_METHODS")
        .title(JavaCodeStyleLocalize.optionBuilderMethods())
        .section(StandardCodeStyle.METHOD_CALL_CHAIN_WRAP.getSection())
        .build();

    public static final CodeStyleProperty<Boolean> KEEP_BUILDER_METHODS_INDENTS = GROUP.bool("KEEP_BUILDER_METHODS_INDENTS")
        .title(JavaCodeStyleLocalize.optionKeepBuilderMethodsIndents())
        .section(StandardCodeStyle.METHOD_CALL_CHAIN_WRAP.getSection())
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_MULTILINE_TEXT_BLOCKS = GROUP.bool("ALIGN_MULTILINE_TEXT_BLOCKS")
        .title(JavaCodeStyleLocalize.optionAlignMultilineTextBlocks())
        .section(JavaCodeStyleLocalize.sectionTextBlocks())
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_CONSECUTIVE_ASSIGNMENTS = GROUP.bool("ALIGN_CONSECUTIVE_ASSIGNMENTS")
        .title(JavaCodeStyleLocalize.optionAlignConsecutiveAssignments())
        .section(StandardCodeStyle.ALIGN_CONSECUTIVE_VARIABLE_DECLARATIONS.getSection())
        .build();

    public static final CodeStyleProperty<Boolean> NEW_LINE_WHEN_BODY_IS_PRESENTED = GROUP.bool("NEW_LINE_WHEN_BODY_IS_PRESENTED")
        .title(JavaCodeStyleLocalize.optionNewLineWhenBodyIsPresented())
        .section(StandardCodeStyle.METHOD_BRACE_STYLE.getSection())
        .build();

    public static final CodeStyleProperty<Boolean> USE_SINGLE_CLASS_IMPORTS = GROUP.bool("USE_SINGLE_CLASS_IMPORTS")
        .title(JavaCodeStyleLocalize.optionUseSingleClassImports())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> USE_FQ_CLASS_NAMES = GROUP.bool("USE_FQ_CLASS_NAMES")
        .title(JavaCodeStyleLocalize.optionUseFqClassNames())
        .build();

    public static final CodeStyleProperty<Boolean> INSERT_INNER_CLASS_IMPORTS = GROUP.bool("INSERT_INNER_CLASS_IMPORTS")
        .title(JavaCodeStyleLocalize.optionInsertInnerClassImports())
        .build();

    public static final CodeStyleProperty<List<String>> DO_NOT_IMPORT_INNER = list("DO_NOT_IMPORT_INNER")
        .title(JavaCodeStyleLocalize.optionDoNotImportInner())
        .oldXml(element -> readItems(element, "CLASS"))
        .build();

    public static final CodeStyleProperty<JavadocClassNames> CLASS_NAMES_IN_JAVADOC =
        GROUP.choice("CLASS_NAMES_IN_JAVADOC", CLASS_NAMES_CHOICES)
            .title(JavaCodeStyleLocalize.optionClassNamesInJavadoc())
            .build();

    public static final CodeStyleProperty<Integer> CLASS_COUNT_TO_USE_IMPORT_ON_DEMAND =
        GROUP.integer("CLASS_COUNT_TO_USE_IMPORT_ON_DEMAND", 0, 999)
            .title(JavaCodeStyleLocalize.optionClassCountToUseImportOnDemand())
            .defaultValue(5)
            .build();

    public static final CodeStyleProperty<Integer> NAMES_COUNT_TO_USE_IMPORT_ON_DEMAND =
        GROUP.integer("NAMES_COUNT_TO_USE_IMPORT_ON_DEMAND", 0, 999)
            .title(JavaCodeStyleLocalize.optionNamesCountToUseImportOnDemand())
            .defaultValue(3)
            .build();

    public static final CodeStyleProperty<PackageEntryTable> PACKAGES_TO_USE_IMPORT_ON_DEMAND =
        packages("PACKAGES_TO_USE_IMPORT_ON_DEMAND", JavaImportLayout.defaultPackages())
            .title(JavaCodeStyleLocalize.optionPackagesToUseImportOnDemand())
            .build();

    public static final CodeStyleProperty<Boolean> LAYOUT_STATIC_IMPORTS_SEPARATELY = GROUP.bool("LAYOUT_STATIC_IMPORTS_SEPARATELY")
        .title(JavaCodeStyleLocalize.optionLayoutStaticImportsSeparately())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<PackageEntryTable> IMPORT_LAYOUT_TABLE =
        GROUP.value("IMPORT_LAYOUT_TABLE", JavaImportLayout.defaultLayout(), JavaImportLayout::parseLayout, JavaImportLayout::layoutToText)
            .oldXml(JavaImportLayout::readOldXmlLayout)
            .title(JavaCodeStyleLocalize.optionImportLayoutTable())
            .externalName("imports_layout")
            .build();

    public static final CodeStyleProperty<Boolean> LAYOUT_ON_DEMAND_IMPORT_FROM_SAME_PACKAGE_FIRST =
        GROUP.bool("LAYOUT_ON_DEMAND_IMPORT_FROM_SAME_PACKAGE_FIRST")
            .title(JavaCodeStyleLocalize.optionLayoutOnDemandImportFromSamePackageFirst())
            .defaultValue(true)
            .build();

    public static final CodeStyleProperty<Boolean> KEEP_BLANK_LINES_BETWEEN_IMPORTS = GROUP.bool("KEEP_BLANK_LINES_BETWEEN_IMPORTS")
        .title(JavaCodeStyleLocalize.optionKeepBlankLinesBetweenImports())
        .build();

    public static final CodeStyleProperty<Boolean> PRESERVE_MODULE_IMPORTS = GROUP.bool("PRESERVE_MODULE_IMPORTS")
        .title(JavaCodeStyleLocalize.optionPreserveModuleImports())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> DELETE_UNUSED_MODULE_IMPORTS = GROUP.bool("DELETE_UNUSED_MODULE_IMPORTS")
        .title(JavaCodeStyleLocalize.optionDeleteUnusedModuleImports())
        .build();

    public static final CodeStyleProperty<Boolean> ENABLE_JAVADOC_FORMATTING = GROUP.bool("ENABLE_JAVADOC_FORMATTING")
        .title(JavaCodeStyleLocalize.optionEnableJavadocFormatting())
        .defaultValue(true)
        .externalName("doc_enable_formatting")
        .build();

    public static final CodeStyleProperty<Boolean> JD_ALIGN_PARAM_COMMENTS = GROUP.bool("JD_ALIGN_PARAM_COMMENTS")
        .title(JavaCodeStyleLocalize.optionJdAlignParamComments())
        .section(JavaCodeStyleLocalize.sectionJavadocAlignment())
        .defaultValue(true)
        .externalName("doc_align_param_comments")
        .enabledWhen(JavaCodeStyle::isJavadocFormatted, true, JavaCodeStyleLocalize.javadocFormattingIsDisabled())
        .build();

    public static final CodeStyleProperty<Boolean> JD_ALIGN_EXCEPTION_COMMENTS = GROUP.bool("JD_ALIGN_EXCEPTION_COMMENTS")
        .title(JavaCodeStyleLocalize.optionJdAlignExceptionComments())
        .section(JavaCodeStyleLocalize.sectionJavadocAlignment())
        .defaultValue(true)
        .externalName("doc_align_exception_comments")
        .enabledWhen(JavaCodeStyle::isJavadocFormatted, true, JavaCodeStyleLocalize.javadocFormattingIsDisabled())
        .build();

    public static final CodeStyleProperty<Boolean> JD_ADD_BLANK_AFTER_DESCRIPTION = GROUP.bool("JD_ADD_BLANK_AFTER_DESCRIPTION")
        .title(JavaCodeStyleLocalize.optionJdAddBlankAfterDescription())
        .section(JavaCodeStyleLocalize.sectionJavadocBlankLines())
        .defaultValue(true)
        .externalName("doc_add_blank_line_after_description")
        .enabledWhen(JavaCodeStyle::isJavadocFormatted, true, JavaCodeStyleLocalize.javadocFormattingIsDisabled())
        .build();

    public static final CodeStyleProperty<Boolean> JD_ADD_BLANK_AFTER_PARM_COMMENTS = GROUP.bool("JD_ADD_BLANK_AFTER_PARM_COMMENTS")
        .title(JavaCodeStyleLocalize.optionJdAddBlankAfterParmComments())
        .section(JavaCodeStyleLocalize.sectionJavadocBlankLines())
        .externalName("doc_add_blank_line_after_param_comments")
        .enabledWhen(JavaCodeStyle::isJavadocFormatted, false, JavaCodeStyleLocalize.javadocFormattingIsDisabled())
        .build();

    public static final CodeStyleProperty<Boolean> JD_ADD_BLANK_AFTER_RETURN = GROUP.bool("JD_ADD_BLANK_AFTER_RETURN")
        .title(JavaCodeStyleLocalize.optionJdAddBlankAfterReturn())
        .section(JavaCodeStyleLocalize.sectionJavadocBlankLines())
        .externalName("doc_add_blank_line_after_return")
        .enabledWhen(JavaCodeStyle::isJavadocFormatted, false, JavaCodeStyleLocalize.javadocFormattingIsDisabled())
        .build();

    public static final CodeStyleProperty<Boolean> JD_KEEP_INVALID_TAGS = GROUP.bool("JD_KEEP_INVALID_TAGS")
        .title(JavaCodeStyleLocalize.optionJdKeepInvalidTags())
        .section(JavaCodeStyleLocalize.sectionJavadocInvalidTags())
        .defaultValue(true)
        .externalName("doc_keep_invalid_tags")
        .enabledWhen(JavaCodeStyle::isJavadocFormatted, true, JavaCodeStyleLocalize.javadocFormattingIsDisabled())
        .build();

    public static final CodeStyleProperty<Boolean> JD_KEEP_EMPTY_PARAMETER = GROUP.bool("JD_KEEP_EMPTY_PARAMETER")
        .title(JavaCodeStyleLocalize.optionJdKeepEmptyParameter())
        .section(JavaCodeStyleLocalize.sectionJavadocInvalidTags())
        .defaultValue(true)
        .externalName("doc_keep_empty_parameter_tag")
        .enabledWhen(JavaCodeStyle::isJavadocFormatted, true, JavaCodeStyleLocalize.javadocFormattingIsDisabled())
        .build();

    public static final CodeStyleProperty<Boolean> JD_KEEP_EMPTY_RETURN = GROUP.bool("JD_KEEP_EMPTY_RETURN")
        .title(JavaCodeStyleLocalize.optionJdKeepEmptyReturn())
        .section(JavaCodeStyleLocalize.sectionJavadocInvalidTags())
        .defaultValue(true)
        .externalName("doc_keep_empty_return_tag")
        .enabledWhen(JavaCodeStyle::isJavadocFormatted, true, JavaCodeStyleLocalize.javadocFormattingIsDisabled())
        .build();

    public static final CodeStyleProperty<Boolean> JD_KEEP_EMPTY_EXCEPTION = GROUP.bool("JD_KEEP_EMPTY_EXCEPTION")
        .title(JavaCodeStyleLocalize.optionJdKeepEmptyException())
        .section(JavaCodeStyleLocalize.sectionJavadocInvalidTags())
        .defaultValue(true)
        .externalName("doc_keep_empty_throws_tag")
        .enabledWhen(JavaCodeStyle::isJavadocFormatted, true, JavaCodeStyleLocalize.javadocFormattingIsDisabled())
        .build();

    public static final CodeStyleProperty<Boolean> JD_LEADING_ASTERISKS_ARE_ENABLED = GROUP.bool("JD_LEADING_ASTERISKS_ARE_ENABLED")
        .title(JavaCodeStyleLocalize.optionJdLeadingAsterisksAreEnabled())
        .section(JavaCodeStyleLocalize.sectionJavadocOther())
        .defaultValue(true)
        .externalName("doc_enable_leading_asterisks")
        .build();

    public static final CodeStyleProperty<Boolean> JD_USE_THROWS_NOT_EXCEPTION = GROUP.bool("JD_USE_THROWS_NOT_EXCEPTION")
        .title(JavaCodeStyleLocalize.optionJdUseThrowsNotException())
        .section(JavaCodeStyleLocalize.sectionJavadocOther())
        .defaultValue(true)
        .externalName("doc_use_throws_not_exception_tag")
        .enabledWhen(JavaCodeStyle::isJavadocFormatted, true, JavaCodeStyleLocalize.javadocFormattingIsDisabled())
        .build();

    public static final CodeStyleProperty<Boolean> JD_P_AT_EMPTY_LINES = GROUP.bool("JD_P_AT_EMPTY_LINES")
        .title(JavaCodeStyleLocalize.optionJdPAtEmptyLines())
        .section(JavaCodeStyleLocalize.sectionJavadocOther())
        .defaultValue(true)
        .externalName("doc_add_p_tag_on_empty_lines")
        .enabledWhen(JavaCodeStyle::isJavadocFormatted, true, JavaCodeStyleLocalize.javadocFormattingIsDisabled())
        .build();

    public static final CodeStyleProperty<Boolean> JD_KEEP_EMPTY_LINES = GROUP.bool("JD_KEEP_EMPTY_LINES")
        .title(JavaCodeStyleLocalize.optionJdKeepEmptyLines())
        .section(JavaCodeStyleLocalize.sectionJavadocOther())
        .defaultValue(true)
        .externalName("doc_keep_empty_lines")
        .enabledWhen(JavaCodeStyle::isJavadocFormatted, true, JavaCodeStyleLocalize.javadocFormattingIsDisabled())
        .build();

    public static final CodeStyleProperty<Boolean> JD_DO_NOT_WRAP_ONE_LINE_COMMENTS = GROUP.bool("JD_DO_NOT_WRAP_ONE_LINE_COMMENTS")
        .title(JavaCodeStyleLocalize.optionJdDoNotWrapOneLineComments())
        .section(JavaCodeStyleLocalize.sectionJavadocOther())
        .externalName("doc_do_not_wrap_if_one_line")
        .enabledWhen(JavaCodeStyle::isJavadocFormatted, false, JavaCodeStyleLocalize.javadocFormattingIsDisabled())
        .build();

    public static final CodeStyleProperty<Boolean> JD_PRESERVE_LINE_FEEDS = GROUP.bool("JD_PRESERVE_LINE_FEEDS")
        .title(JavaCodeStyleLocalize.optionJdPreserveLineFeeds())
        .section(JavaCodeStyleLocalize.sectionJavadocOther())
        .externalName("doc_preserve_line_breaks")
        .enabledWhen(JavaCodeStyle::isJavadocFormatted, false, JavaCodeStyleLocalize.javadocFormattingIsDisabled())
        .build();

    public static final CodeStyleProperty<Boolean> JD_PARAM_DESCRIPTION_ON_NEW_LINE = GROUP.bool("JD_PARAM_DESCRIPTION_ON_NEW_LINE")
        .title(JavaCodeStyleLocalize.optionJdParamDescriptionOnNewLine())
        .section(JavaCodeStyleLocalize.sectionJavadocOther())
        .externalName("doc_param_description_on_new_line")
        .enabledWhen(JavaCodeStyle::isJavadocFormatted, false, JavaCodeStyleLocalize.javadocFormattingIsDisabled())
        .build();

    public static final CodeStyleProperty<Boolean> JD_INDENT_ON_CONTINUATION = GROUP.bool("JD_INDENT_ON_CONTINUATION")
        .title(JavaCodeStyleLocalize.optionJdIndentOnContinuation())
        .section(JavaCodeStyleLocalize.sectionJavadocOther())
        .externalName("doc_indent_on_continuation")
        .enabledWhen(JavaCodeStyle::isJavadocFormatted, false, JavaCodeStyleLocalize.javadocFormattingIsDisabled())
        .build();

    private JavaCodeStyle() {
    }

    /**
     * @return the code style of Java for the file of the element
     */
    @RequiredReadAction
    public static CodeStyleValues of(PsiElement element) {
        PsiFile file = element.getContainingFile();
        return of(file == null ? CodeStyle.getSettings(element.getProject()) : CodeStyle.getSettings(file));
    }

    public static CodeStyleValues of(CodeStyleSettings settings) {
        return settings.getValues(JavaLanguage.INSTANCE);
    }

    /**
     * @return whether the inner class is imported, and not only its outer one
     */
    public static boolean isInnerClassImported(CodeStyleValues values, String shortClassName) {
        return values.get(INSERT_INNER_CLASS_IMPORTS) && !values.get(DO_NOT_IMPORT_INNER).contains(shortClassName);
    }

    private static CodeStyleProperty.Builder<List<String>> list(String name) {
        return GROUP.value(name, List.of(), JavaCodeStyle::parseList, list -> String.join(",", list));
    }

    private static CodeStyleProperty.Builder<PackageEntryTable> packages(String name, PackageEntryTable defaultValue) {
        return GROUP.value(name, defaultValue, JavaImportLayout::parse, JavaImportLayout::toText).oldXml(JavaImportLayout::readOldXml);
    }

    private static boolean isJavadocFormatted(CodeStyleValues values) {
        return values.get(ENABLE_JAVADOC_FORMATTING);
    }

    private static List<String> parseList(String text) {
        List<String> result = new ArrayList<>();
        for (String part : text.split(",")) {
            String item = part.trim();
            if (!item.isEmpty()) {
                result.add(item);
            }
        }
        return List.copyOf(result);
    }

    private static List<String> readItems(Element element, String itemName) {
        List<String> result = new ArrayList<>();
        for (Element item : element.getChildren(itemName)) {
            String name = item.getAttributeValue("name");
            if (name != null) {
                result.add(name);
            }
        }
        return List.copyOf(result);
    }
}
