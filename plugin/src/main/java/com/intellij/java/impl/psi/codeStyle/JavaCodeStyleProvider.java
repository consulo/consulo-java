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
import com.intellij.java.language.LanguageLevel;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.component.ExtensionImpl;
import consulo.java.localize.JavaCodeStyleLocalize;
import consulo.language.Language;
import consulo.language.codeStyle.property.CodeStyleDescription;
import consulo.language.codeStyle.property.CodeStylePage;
import consulo.language.codeStyle.property.LanguageCodeStyleProvider;
import consulo.language.codeStyle.property.StandardCodeStyle;
import consulo.language.codeStyle.property.StandardCodeStylePages;
import consulo.language.codeStyle.property.StandardIndents;
import consulo.localize.LocalizeValue;

import java.util.List;

/**
 * @author VISTALL
 * @since 2026-12-27
 */
@ExtensionImpl
public class JavaCodeStyleProvider implements LanguageCodeStyleProvider {
    @Override
    public Language getLanguage() {
        return JavaLanguage.INSTANCE;
    }

    @Override
    public void describe(CodeStyleDescription description) {
        description.group(JavaCodeStyle.GROUP);
        description.docComments(
            JavaCodeStyle.ENABLE_JAVADOC_FORMATTING,
            JavaCodeStyle.JD_LEADING_ASTERISKS_ARE_ENABLED,
            List.of(JavaCodeStyle.JD_KEEP_EMPTY_PARAMETER, JavaCodeStyle.JD_KEEP_EMPTY_RETURN, JavaCodeStyle.JD_KEEP_EMPTY_EXCEPTION)
        );
        description.prepareSample(file -> file.putUserData(PsiUtil.FILE_LANGUAGE_LEVEL_KEY, LanguageLevel.HIGHEST));

        description.indents(StandardIndents.SMART)
            .add(StandardCodeStyle.LABEL_INDENT_SIZE)
            .add(StandardCodeStyle.LABEL_INDENT_ABSOLUTE)
            .add(StandardCodeStyle.DO_NOT_INDENT_TOP_LEVEL_CLASS_MEMBERS)
            .add(StandardCodeStyle.USE_RELATIVE_INDENTS);
        description.page(StandardCodeStylePages.INDENTS).sample(JavaCodeStyleLocalize.codestyleIndents(), JavaFileType.INSTANCE);

        describeSpaces(description);
        describeBlankLines(description);
        describeWrapping(description);
        describeImports(description);
        describeJavadoc(description);
        describeCodeGeneration(description);
    }

    private static void describeSpaces(CodeStyleDescription description) {
        description.page(StandardCodeStylePages.SPACES)
            .sample(JavaCodeStyleLocalize.codestyleSpaces(), JavaFileType.INSTANCE)
            .add(
                StandardCodeStyle.SPACE_BEFORE_METHOD_PARENTHESES,
                StandardCodeStyle.SPACE_BEFORE_METHOD_CALL_PARENTHESES,
                StandardCodeStyle.SPACE_BEFORE_IF_PARENTHESES,
                StandardCodeStyle.SPACE_BEFORE_FOR_PARENTHESES,
                StandardCodeStyle.SPACE_BEFORE_WHILE_PARENTHESES,
                StandardCodeStyle.SPACE_BEFORE_SWITCH_PARENTHESES,
                StandardCodeStyle.SPACE_BEFORE_TRY_PARENTHESES,
                StandardCodeStyle.SPACE_BEFORE_CATCH_PARENTHESES,
                StandardCodeStyle.SPACE_BEFORE_SYNCHRONIZED_PARENTHESES,
                StandardCodeStyle.SPACE_BEFORE_ANOTATION_PARAMETER_LIST,
                StandardCodeStyle.SPACE_AROUND_ASSIGNMENT_OPERATORS,
                StandardCodeStyle.SPACE_AROUND_LOGICAL_OPERATORS,
                StandardCodeStyle.SPACE_AROUND_EQUALITY_OPERATORS,
                StandardCodeStyle.SPACE_AROUND_RELATIONAL_OPERATORS,
                StandardCodeStyle.SPACE_AROUND_BITWISE_OPERATORS,
                StandardCodeStyle.SPACE_AROUND_ADDITIVE_OPERATORS,
                StandardCodeStyle.SPACE_AROUND_MULTIPLICATIVE_OPERATORS,
                StandardCodeStyle.SPACE_AROUND_SHIFT_OPERATORS,
                StandardCodeStyle.SPACE_AROUND_UNARY_OPERATOR,
                StandardCodeStyle.SPACE_AROUND_LAMBDA_ARROW,
                StandardCodeStyle.SPACE_AROUND_METHOD_REF_DBL_COLON,
                StandardCodeStyle.SPACE_BEFORE_CLASS_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_METHOD_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_IF_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_ELSE_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_FOR_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_WHILE_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_DO_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_SWITCH_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_TRY_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_CATCH_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_FINALLY_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_SYNCHRONIZED_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_ARRAY_INITIALIZER_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_ANNOTATION_ARRAY_INITIALIZER_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_ELSE_KEYWORD,
                StandardCodeStyle.SPACE_BEFORE_WHILE_KEYWORD,
                StandardCodeStyle.SPACE_BEFORE_CATCH_KEYWORD,
                StandardCodeStyle.SPACE_BEFORE_FINALLY_KEYWORD,
                StandardCodeStyle.SPACE_WITHIN_BRACES,
                StandardCodeStyle.SPACE_WITHIN_BRACKETS,
                StandardCodeStyle.SPACE_WITHIN_ARRAY_INITIALIZER_BRACES,
                StandardCodeStyle.SPACE_WITHIN_EMPTY_ARRAY_INITIALIZER_BRACES,
                StandardCodeStyle.SPACE_WITHIN_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_METHOD_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_EMPTY_METHOD_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_METHOD_CALL_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_EMPTY_METHOD_CALL_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_IF_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_FOR_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_WHILE_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_SWITCH_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_TRY_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_CATCH_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_SYNCHRONIZED_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_CAST_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_ANNOTATION_PARENTHESES,
                StandardCodeStyle.SPACE_BEFORE_QUEST,
                StandardCodeStyle.SPACE_AFTER_QUEST,
                StandardCodeStyle.SPACE_BEFORE_COLON,
                StandardCodeStyle.SPACE_AFTER_COLON,
                StandardCodeStyle.SPACE_AFTER_COMMA_IN_TYPE_ARGUMENTS,
                StandardCodeStyle.SPACE_BEFORE_TYPE_PARAMETER_LIST,
                StandardCodeStyle.SPACE_BEFORE_COMMA,
                StandardCodeStyle.SPACE_AFTER_COMMA,
                StandardCodeStyle.SPACE_BEFORE_SEMICOLON,
                StandardCodeStyle.SPACE_AFTER_SEMICOLON,
                StandardCodeStyle.SPACE_AFTER_TYPE_CAST,
                JavaCodeStyle.SPACES_WITHIN_ANGLE_BRACKETS,
                JavaCodeStyle.SPACE_AFTER_CLOSING_ANGLE_BRACKET_IN_TYPE_ARGUMENT,
                JavaCodeStyle.SPACE_BEFORE_OPENING_ANGLE_BRACKET_IN_TYPE_PARAMETER,
                JavaCodeStyle.SPACE_AROUND_TYPE_BOUNDS_IN_TYPE_PARAMETERS,
                JavaCodeStyle.SPACE_BEFORE_COLON_IN_FOREACH,
                JavaCodeStyle.SPACE_INSIDE_ONE_LINE_ENUM_BRACES,
                JavaCodeStyle.STRIP_WHITESPACE_FROM_BLANK_LINES_IN_TEXT_BLOCKS,
                JavaCodeStyle.SPACES_INSIDE_BLOCK_BRACES_WHEN_BODY_IS_PRESENT,
                JavaCodeStyle.SPACE_AROUND_ANNOTATION_EQ,
                JavaCodeStyle.SPACE_WITHIN_RECORD_HEADER,
                JavaCodeStyle.SPACE_WITHIN_DECONSTRUCTION_LIST,
                JavaCodeStyle.SPACE_BEFORE_DECONSTRUCTION_LIST
            );
    }

    private static void describeBlankLines(CodeStyleDescription description) {
        description.page(StandardCodeStylePages.BLANK_LINES)
            .sample(JavaCodeStyleLocalize.codestyleBlanklines(), JavaFileType.INSTANCE)
            .add(
                StandardCodeStyle.KEEP_BLANK_LINES_IN_DECLARATIONS,
                StandardCodeStyle.KEEP_BLANK_LINES_IN_CODE,
                StandardCodeStyle.KEEP_BLANK_LINES_BEFORE_RBRACE,
                StandardCodeStyle.BLANK_LINES_BEFORE_PACKAGE,
                StandardCodeStyle.BLANK_LINES_AFTER_PACKAGE,
                StandardCodeStyle.BLANK_LINES_BEFORE_IMPORTS,
                StandardCodeStyle.BLANK_LINES_AFTER_IMPORTS,
                StandardCodeStyle.BLANK_LINES_AROUND_CLASS,
                StandardCodeStyle.BLANK_LINES_AFTER_CLASS_HEADER,
                StandardCodeStyle.BLANK_LINES_BEFORE_CLASS_END,
                StandardCodeStyle.BLANK_LINES_AFTER_ANONYMOUS_CLASS_HEADER,
                StandardCodeStyle.BLANK_LINES_AROUND_FIELD_IN_INTERFACE,
                StandardCodeStyle.BLANK_LINES_AROUND_FIELD,
                StandardCodeStyle.BLANK_LINES_AROUND_METHOD_IN_INTERFACE,
                StandardCodeStyle.BLANK_LINES_AROUND_METHOD,
                StandardCodeStyle.BLANK_LINES_BEFORE_METHOD_BODY,
                JavaCodeStyle.KEEP_BLANK_LINES_BETWEEN_PACKAGE_DECLARATION_AND_HEADER,
                JavaCodeStyle.BLANK_LINES_AROUND_FIELD_WITH_ANNOTATIONS,
                JavaCodeStyle.BLANK_LINES_AROUND_INITIALIZER,
                JavaCodeStyle.BLANK_LINES_BETWEEN_RECORD_COMPONENTS
            );
    }

    private static void describeWrapping(CodeStyleDescription description) {
        description.page(StandardCodeStylePages.WRAPPING)
            .sample(JavaCodeStyleLocalize.codestyleWrapping(), JavaFileType.INSTANCE)
            .sampleRightMargin(37)
            .add(
                StandardCodeStyle.RIGHT_MARGIN,
                StandardCodeStyle.VISUAL_GUIDES,
                StandardCodeStyle.WRAP_ON_TYPING,
                StandardCodeStyle.KEEP_CONTROL_STATEMENT_IN_ONE_LINE,
                StandardCodeStyle.KEEP_LINE_BREAKS,
                StandardCodeStyle.KEEP_FIRST_COLUMN_COMMENT,
                StandardCodeStyle.CALL_PARAMETERS_WRAP,
                StandardCodeStyle.PREFER_PARAMETERS_WRAP,
                StandardCodeStyle.CALL_PARAMETERS_LPAREN_ON_NEXT_LINE,
                StandardCodeStyle.CALL_PARAMETERS_RPAREN_ON_NEXT_LINE,
                StandardCodeStyle.METHOD_PARAMETERS_WRAP,
                StandardCodeStyle.METHOD_PARAMETERS_LPAREN_ON_NEXT_LINE,
                StandardCodeStyle.METHOD_PARAMETERS_RPAREN_ON_NEXT_LINE,
                StandardCodeStyle.RESOURCE_LIST_WRAP,
                StandardCodeStyle.RESOURCE_LIST_LPAREN_ON_NEXT_LINE,
                StandardCodeStyle.RESOURCE_LIST_RPAREN_ON_NEXT_LINE,
                StandardCodeStyle.EXTENDS_LIST_WRAP,
                StandardCodeStyle.THROWS_LIST_WRAP,
                StandardCodeStyle.EXTENDS_KEYWORD_WRAP,
                StandardCodeStyle.THROWS_KEYWORD_WRAP,
                StandardCodeStyle.METHOD_CALL_CHAIN_WRAP,
                StandardCodeStyle.PARENTHESES_EXPRESSION_LPAREN_WRAP,
                StandardCodeStyle.PARENTHESES_EXPRESSION_RPAREN_WRAP,
                StandardCodeStyle.BINARY_OPERATION_WRAP,
                StandardCodeStyle.BINARY_OPERATION_SIGN_ON_NEXT_LINE,
                StandardCodeStyle.TERNARY_OPERATION_WRAP,
                StandardCodeStyle.TERNARY_OPERATION_SIGNS_ON_NEXT_LINE,
                StandardCodeStyle.MODIFIER_LIST_WRAP,
                StandardCodeStyle.KEEP_SIMPLE_BLOCKS_IN_ONE_LINE,
                StandardCodeStyle.KEEP_SIMPLE_METHODS_IN_ONE_LINE,
                StandardCodeStyle.KEEP_SIMPLE_LAMBDAS_IN_ONE_LINE,
                StandardCodeStyle.KEEP_SIMPLE_CLASSES_IN_ONE_LINE,
                StandardCodeStyle.KEEP_MULTIPLE_EXPRESSIONS_IN_ONE_LINE,
                StandardCodeStyle.FOR_STATEMENT_WRAP,
                StandardCodeStyle.FOR_STATEMENT_LPAREN_ON_NEXT_LINE,
                StandardCodeStyle.FOR_STATEMENT_RPAREN_ON_NEXT_LINE,
                StandardCodeStyle.ARRAY_INITIALIZER_WRAP,
                StandardCodeStyle.ARRAY_INITIALIZER_LBRACE_ON_NEXT_LINE,
                StandardCodeStyle.ARRAY_INITIALIZER_RBRACE_ON_NEXT_LINE,
                StandardCodeStyle.ASSIGNMENT_WRAP,
                StandardCodeStyle.PLACE_ASSIGNMENT_SIGN_ON_NEXT_LINE,
                StandardCodeStyle.ASSERT_STATEMENT_WRAP,
                StandardCodeStyle.ASSERT_STATEMENT_COLON_ON_NEXT_LINE,
                StandardCodeStyle.IF_BRACE_FORCE,
                StandardCodeStyle.DOWHILE_BRACE_FORCE,
                StandardCodeStyle.WHILE_BRACE_FORCE,
                StandardCodeStyle.FOR_BRACE_FORCE,
                StandardCodeStyle.WRAP_LONG_LINES,
                StandardCodeStyle.METHOD_ANNOTATION_WRAP,
                StandardCodeStyle.CLASS_ANNOTATION_WRAP,
                StandardCodeStyle.FIELD_ANNOTATION_WRAP,
                StandardCodeStyle.PARAMETER_ANNOTATION_WRAP,
                StandardCodeStyle.VARIABLE_ANNOTATION_WRAP,
                StandardCodeStyle.ALIGN_MULTILINE_CHAINED_METHODS,
                StandardCodeStyle.ALIGN_MULTILINE_PARAMETERS,
                StandardCodeStyle.ALIGN_MULTILINE_PARAMETERS_IN_CALLS,
                StandardCodeStyle.ALIGN_MULTILINE_RESOURCES,
                StandardCodeStyle.ALIGN_MULTILINE_FOR,
                StandardCodeStyle.ALIGN_MULTILINE_BINARY_OPERATION,
                StandardCodeStyle.ALIGN_MULTILINE_ASSIGNMENT,
                StandardCodeStyle.ALIGN_MULTILINE_TERNARY_OPERATION,
                StandardCodeStyle.ALIGN_MULTILINE_THROWS_LIST,
                StandardCodeStyle.ALIGN_THROWS_KEYWORD,
                StandardCodeStyle.ALIGN_MULTILINE_EXTENDS_LIST,
                StandardCodeStyle.ALIGN_MULTILINE_METHOD_BRACKETS,
                StandardCodeStyle.ALIGN_MULTILINE_PARENTHESIZED_EXPRESSION,
                StandardCodeStyle.ALIGN_MULTILINE_ARRAY_INITIALIZER_EXPRESSION,
                StandardCodeStyle.ALIGN_GROUP_FIELD_DECLARATIONS,
                StandardCodeStyle.BRACE_STYLE,
                StandardCodeStyle.CLASS_BRACE_STYLE,
                StandardCodeStyle.METHOD_BRACE_STYLE,
                StandardCodeStyle.LAMBDA_BRACE_STYLE,
                StandardCodeStyle.DO_NOT_INDENT_TOP_LEVEL_CLASS_MEMBERS,
                StandardCodeStyle.ELSE_ON_NEW_LINE,
                StandardCodeStyle.WHILE_ON_NEW_LINE,
                StandardCodeStyle.CATCH_ON_NEW_LINE,
                StandardCodeStyle.FINALLY_ON_NEW_LINE,
                StandardCodeStyle.INDENT_CASE_FROM_SWITCH,
                StandardCodeStyle.CASE_STATEMENT_ON_NEW_LINE,
                StandardCodeStyle.SPECIAL_ELSE_IF_TREATMENT,
                StandardCodeStyle.ENUM_CONSTANTS_WRAP,
                StandardCodeStyle.ALIGN_CONSECUTIVE_VARIABLE_DECLARATIONS,
                StandardCodeStyle.ALIGN_SUBSEQUENT_SIMPLE_METHODS,
                StandardCodeStyle.WRAP_FIRST_METHOD_IN_CALL_CHAIN,
                JavaCodeStyle.ANNOTATION_PARAMETER_WRAP,
                JavaCodeStyle.ALIGN_MULTILINE_ANNOTATION_PARAMETERS,
                JavaCodeStyle.NEW_LINE_AFTER_LPAREN_IN_ANNOTATION,
                JavaCodeStyle.RPAREN_ON_NEW_LINE_IN_ANNOTATION,
                JavaCodeStyle.DO_NOT_WRAP_AFTER_SINGLE_ANNOTATION,
                JavaCodeStyle.DO_NOT_WRAP_AFTER_SINGLE_ANNOTATION_IN_PARAMETER,
                JavaCodeStyle.ENUM_FIELD_ANNOTATION_WRAP,
                JavaCodeStyle.RECORD_COMPONENTS_WRAP,
                JavaCodeStyle.ALIGN_MULTILINE_RECORDS,
                JavaCodeStyle.NEW_LINE_AFTER_LPAREN_IN_RECORD_HEADER,
                JavaCodeStyle.RPAREN_ON_NEW_LINE_IN_RECORD_HEADER,
                JavaCodeStyle.ANNOTATION_NEW_LINE_IN_RECORD_COMPONENT,
                JavaCodeStyle.DECONSTRUCTION_LIST_WRAP,
                JavaCodeStyle.ALIGN_MULTILINE_DECONSTRUCTION_LIST_COMPONENTS,
                JavaCodeStyle.NEW_LINE_AFTER_LPAREN_IN_DECONSTRUCTION_PATTERN,
                JavaCodeStyle.RPAREN_ON_NEW_LINE_IN_DECONSTRUCTION_PATTERN,
                JavaCodeStyle.MULTI_CATCH_TYPES_WRAP,
                JavaCodeStyle.ALIGN_TYPES_IN_MULTI_CATCH,
                JavaCodeStyle.SWITCH_EXPRESSIONS_WRAP,
                JavaCodeStyle.WRAP_SEMICOLON_AFTER_CALL_CHAIN,
                JavaCodeStyle.BUILDER_METHODS,
                JavaCodeStyle.KEEP_BUILDER_METHODS_INDENTS,
                JavaCodeStyle.NEW_LINE_WHEN_BODY_IS_PRESENTED,
                JavaCodeStyle.ALIGN_MULTILINE_TEXT_BLOCKS,
                JavaCodeStyle.ALIGN_CONSECUTIVE_ASSIGNMENTS
            );
    }

    private static void describeImports(CodeStyleDescription description) {
        CodeStylePage page = description.page(JavaCodeStyle.IMPORTS);
        page.section(LocalizeValue.empty())
            .add(JavaCodeStyle.USE_SINGLE_CLASS_IMPORTS)
            .add(JavaCodeStyle.USE_FQ_CLASS_NAMES)
            .add(JavaCodeStyle.INSERT_INNER_CLASS_IMPORTS)
            .add(JavaCodeStyle.DO_NOT_IMPORT_INNER)
            .add(JavaCodeStyle.CLASS_NAMES_IN_JAVADOC)
            .add(JavaCodeStyle.CLASS_COUNT_TO_USE_IMPORT_ON_DEMAND)
            .add(JavaCodeStyle.NAMES_COUNT_TO_USE_IMPORT_ON_DEMAND)
            .add(
                JavaCodeStyle.PACKAGES_TO_USE_IMPORT_ON_DEMAND,
                onChange -> new PackageListField(JavaCodeStyle.PACKAGES_TO_USE_IMPORT_ON_DEMAND.getTitle(), false, onChange)
            )
            .add(
                JavaCodeStyle.IMPORT_LAYOUT_TABLE,
                onChange -> new PackageListField(JavaCodeStyle.IMPORT_LAYOUT_TABLE.getTitle(), true, onChange)
            )
            .add(JavaCodeStyle.LAYOUT_STATIC_IMPORTS_SEPARATELY)
            .add(JavaCodeStyle.LAYOUT_ON_DEMAND_IMPORT_FROM_SAME_PACKAGE_FIRST)
            .add(JavaCodeStyle.KEEP_BLANK_LINES_BETWEEN_IMPORTS)
            .add(JavaCodeStyle.PRESERVE_MODULE_IMPORTS)
            .add(JavaCodeStyle.DELETE_UNUSED_MODULE_IMPORTS);
    }

    private static void describeJavadoc(CodeStyleDescription description) {
        CodeStylePage page = description.page(JavaCodeStyle.JAVADOC)
            .sample(JavaCodeStyleLocalize.codestyleJavadoc(), JavaFileType.INSTANCE)
            .sampleRightMargin(47);
        page.section(LocalizeValue.empty()).add(JavaCodeStyle.ENABLE_JAVADOC_FORMATTING);
        page.add(
            JavaCodeStyle.JD_ALIGN_PARAM_COMMENTS,
            JavaCodeStyle.JD_ALIGN_EXCEPTION_COMMENTS,
            JavaCodeStyle.JD_ADD_BLANK_AFTER_DESCRIPTION,
            JavaCodeStyle.JD_ADD_BLANK_AFTER_PARM_COMMENTS,
            JavaCodeStyle.JD_ADD_BLANK_AFTER_RETURN,
            JavaCodeStyle.JD_KEEP_INVALID_TAGS,
            JavaCodeStyle.JD_KEEP_EMPTY_PARAMETER,
            JavaCodeStyle.JD_KEEP_EMPTY_RETURN,
            JavaCodeStyle.JD_KEEP_EMPTY_EXCEPTION,
            JavaCodeStyle.JD_LEADING_ASTERISKS_ARE_ENABLED,
            JavaCodeStyle.JD_USE_THROWS_NOT_EXCEPTION,
            JavaCodeStyle.JD_P_AT_EMPTY_LINES,
            JavaCodeStyle.JD_KEEP_EMPTY_LINES,
            JavaCodeStyle.JD_DO_NOT_WRAP_ONE_LINE_COMMENTS,
            JavaCodeStyle.JD_PRESERVE_LINE_FEEDS,
            JavaCodeStyle.JD_PARAM_DESCRIPTION_ON_NEW_LINE,
            JavaCodeStyle.JD_INDENT_ON_CONTINUATION
        );
        page.section(JavaCodeStyle.JD_KEEP_EMPTY_LINES.getSection()).add(StandardCodeStyle.WRAP_COMMENTS);
    }

    private static void describeCodeGeneration(CodeStyleDescription description) {
        description.page(StandardCodeStylePages.CODE_GENERATION)
            .section(JavaCodeStyleLocalize.sectionNaming())
            .grid(JavaCodeStyleLocalize.namingColumnPrefix(), JavaCodeStyleLocalize.namingColumnSuffix())
            .line(JavaCodeStyleLocalize.namingField(), JavaCodeStyle.FIELD_NAME_PREFIX, JavaCodeStyle.FIELD_NAME_SUFFIX)
            .line(
                JavaCodeStyleLocalize.namingStaticField(),
                JavaCodeStyle.STATIC_FIELD_NAME_PREFIX,
                JavaCodeStyle.STATIC_FIELD_NAME_SUFFIX
            )
            .line(JavaCodeStyleLocalize.namingParameter(), JavaCodeStyle.PARAMETER_NAME_PREFIX, JavaCodeStyle.PARAMETER_NAME_SUFFIX)
            .line(
                JavaCodeStyleLocalize.namingLocalVariable(),
                JavaCodeStyle.LOCAL_VARIABLE_NAME_PREFIX,
                JavaCodeStyle.LOCAL_VARIABLE_NAME_SUFFIX
            )
            .line(JavaCodeStyleLocalize.namingSubclass(), JavaCodeStyle.SUBCLASS_NAME_PREFIX, JavaCodeStyle.SUBCLASS_NAME_SUFFIX)
            .line(JavaCodeStyleLocalize.namingTestClass(), JavaCodeStyle.TEST_NAME_PREFIX, JavaCodeStyle.TEST_NAME_SUFFIX);
        description.page(StandardCodeStylePages.CODE_GENERATION)
            .add(
                JavaCodeStyle.PREFER_LONGER_NAMES,
                JavaCodeStyle.GENERATE_FINAL_LOCALS,
                JavaCodeStyle.GENERATE_FINAL_PARAMETERS,
                JavaCodeStyle.USE_EXTERNAL_ANNOTATIONS,
                JavaCodeStyle.GENERATE_USE_TYPE_ANNOTATION_BEFORE_TYPE,
                JavaCodeStyle.INSERT_OVERRIDE_ANNOTATION,
                JavaCodeStyle.REPEAT_SYNCHRONIZED,
                JavaCodeStyle.REPEAT_ANNOTATIONS,
                JavaCodeStyle.REPLACE_INSTANCEOF_AND_CAST,
                JavaCodeStyle.REPLACE_NULL_CHECK,
                JavaCodeStyle.REPLACE_SUM,
                StandardCodeStyle.LINE_COMMENT_AT_FIRST_COLUMN,
                StandardCodeStyle.LINE_COMMENT_ADD_SPACE,
                StandardCodeStyle.BLOCK_COMMENT_AT_FIRST_COLUMN
            );
    }
}
