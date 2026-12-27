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
package consulo.java.it.codeStyle;

import com.intellij.java.impl.codeInsight.generation.GenerateEqualsHelper;
import com.intellij.java.impl.psi.codeStyle.JavaCodeStyle;
import com.intellij.java.impl.refactoring.util.ModifierListUtil;
import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.LanguageLevel;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiField;
import com.intellij.java.language.psi.PsiJavaFile;
import com.intellij.java.language.psi.PsiMethod;
import com.intellij.java.language.psi.PsiModifierList;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import consulo.application.ReadAction;
import consulo.application.WriteAction;
import consulo.application.internal.TransferredWriteActionService;
import consulo.document.Document;
import consulo.it.AllowLogError;
import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
import consulo.it.HeadlessProjects;
import consulo.java.it.JavaSourceProject;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.CodeStyleSettingsManager;
import consulo.language.codeStyle.DocCommentSettings;
import consulo.language.codeStyle.PackageEntry;
import consulo.language.codeStyle.WrapType;
import consulo.language.codeStyle.internal.state.CodeStyleSchemeState;
import consulo.language.codeStyle.internal.state.CodeStyleXml;
import consulo.language.codeStyle.property.CodeStyleDescription;
import consulo.language.codeStyle.property.CodeStyleProperty;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.codeStyle.property.StandardCodeStyle;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import consulo.undoRedo.CommandProcessor;
import consulo.util.jdom.JDOMUtil;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.StringReader;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The code style of Java, from the saved state to the formatted text.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
@ExtendWith(HeadlessProjectExtension.class)
public class JavaCodeStyleTest {
    /**
     * As the versions before the properties have written it, with everything that has elements of its own.
     */
    private static final String OLD_XML = """
        <value version="173">
          <JavaCodeStyleSettings>
            <option name="FIELD_NAME_PREFIX" value="my" />
            <option name="CLASS_NAMES_IN_JAVADOC" value="3" />
            <option name="RECORD_COMPONENTS_WRAP" value="5" />
            <option name="CLASS_COUNT_TO_USE_IMPORT_ON_DEMAND" value="99" />
            <option name="PACKAGES_TO_USE_IMPORT_ON_DEMAND">
              <value />
            </option>
            <option name="IMPORT_LAYOUT_TABLE">
              <value>
                <package name="com.example" withSubpackages="true" static="false" />
                <emptyLine />
                <package name="" withSubpackages="true" static="false" />
                <package name="org.junit" withSubpackages="false" static="true" />
                <package name="" withSubpackages="true" static="true" />
              </value>
            </option>
            <option name="JD_KEEP_EMPTY_LINES" value="false" />
            <option name="OF_A_NEWER_VERSION" value="x" />
            <REPEAT_ANNOTATIONS>
              <ANNO name="com.example.Safe" />
              <ANNO name="com.example.Slow" />
            </REPEAT_ANNOTATIONS>
            <DO_NOT_IMPORT_INNER>
              <CLASS name="Builder" />
            </DO_NOT_IMPORT_INNER>
          </JavaCodeStyleSettings>
          <codeStyleSettings language="JAVA">
            <option name="KEEP_LINE_BREAKS" value="false" />
            <indentOptions>
              <option name="INDENT_SIZE" value="2" />
            </indentOptions>
            <arrangement>
              <rules>
                <section>
                  <rule>
                    <match>
                      <AND>
                        <FIELD>true</FIELD>
                        <STATIC>false</STATIC>
                      </AND>
                    </match>
                  </rule>
                </section>
              </rules>
            </arrangement>
          </codeStyleSettings>
        </value>
        """;

    @Test
    public void oldSettingsAreRead() throws Exception {
        CodeStyleSettings settings = load(OLD_XML);
        CodeStyleValues values = JavaCodeStyle.of(settings);
        assertThat(values.get(JavaCodeStyle.FIELD_NAME_PREFIX)).isEqualTo("my");
        assertThat(values.get(JavaCodeStyle.CLASS_NAMES_IN_JAVADOC)).isEqualTo(JavaCodeStyle.JavadocClassNames.NEVER);
        assertThat(values.get(JavaCodeStyle.RECORD_COMPONENTS_WRAP)).isEqualTo(WrapType.CHOP_DOWN_IF_LONG);
        assertThat(values.get(JavaCodeStyle.CLASS_COUNT_TO_USE_IMPORT_ON_DEMAND)).isEqualTo(99);
        assertThat(values.get(JavaCodeStyle.PACKAGES_TO_USE_IMPORT_ON_DEMAND).getEntries()).as("made empty").isEmpty();
        assertThat(values.get(JavaCodeStyle.IMPORT_LAYOUT_TABLE).getEntries()).containsExactly(
            PackageEntry.ALL_MODULE_IMPORTS,
            new PackageEntry(false, "com.example", true),
            PackageEntry.BLANK_LINE_ENTRY,
            PackageEntry.ALL_OTHER_IMPORTS_ENTRY,
            new PackageEntry(true, "org.junit", false),
            PackageEntry.ALL_OTHER_STATIC_IMPORTS_ENTRY
        );
        assertThat(values.get(JavaCodeStyle.REPEAT_ANNOTATIONS)).containsExactly("com.example.Safe", "com.example.Slow");
        assertThat(values.get(JavaCodeStyle.DO_NOT_IMPORT_INNER)).containsExactly("Builder");
        assertThat(values.get(StandardCodeStyle.KEEP_LINE_BREAKS)).isFalse();
        assertThat(values.get(StandardCodeStyle.INDENT_SIZE)).isEqualTo(2);
        assertThat(settings.getCommonSettings(JavaLanguage.INSTANCE).getArrangementSettings()).isNotNull();
    }

    @Test
    public void stateIsReadBack() throws Exception {
        CodeStyleSettings settings = load(OLD_XML);
        CodeStyleSchemeState state = settings.getState();
        assertThat(state.getGroup("JavaCodeStyleSettings"))
            .containsEntry("IMPORT_LAYOUT_TABLE", "com.example.**,|,*,$org.junit.*,$*")
            .containsEntry("REPEAT_ANNOTATIONS", "com.example.Safe,com.example.Slow")
            .containsEntry("PACKAGES_TO_USE_IMPORT_ON_DEMAND", "")
            .containsEntry("RECORD_COMPONENTS_WRAP", "on_every_item")
            .containsEntry("OF_A_NEWER_VERSION", "x")
            .doesNotContainKey("JD_ALIGN_PARAM_COMMENTS");
        assertThat(state.xml).as("nothing is left as xml").isNull();
        assertThat(state.arrangements.get("JAVA")).contains("<FIELD>true</FIELD>", "<STATIC>false</STATIC>");

        CodeStyleSettings again = new CodeStyleSettings();
        again.loadState(state);
        assertThat(again.getState()).isEqualTo(state);
        assertThat(again.getCommonSettings(JavaLanguage.INSTANCE).getArrangementSettings())
            .isEqualTo(settings.getCommonSettings(JavaLanguage.INSTANCE).getArrangementSettings());
        assertThat(again).isEqualTo(settings);

        CodeStyleSettings clone = settings.clone();
        assertThat(clone.getState()).isEqualTo(state);
    }

    @Test
    public void nothingIsWrittenForDefaults() {
        CodeStyleSchemeState state = new CodeStyleSettings().getState();
        assertThat(state.getGroup("JavaCodeStyleSettings")).isNull();
        assertThat(state.getLanguage("JAVA")).isNull();
        assertThat(state.arrangements).isNull();
    }

    /**
     * A project shared with IntelliJ IDEA has these in its {@code .editorconfig}.
     */
    @Test
    public void namesOfIntellijIdea() {
        CodeStyleDescription description = CodeStyleDescription.forLanguage(JavaLanguage.INSTANCE);
        assertThat(description.getExternalId()).isEqualTo("java");
        assertExternalName(description, "imports_layout", JavaCodeStyle.IMPORT_LAYOUT_TABLE);
        assertExternalName(description, "packages_to_use_import_on_demand", JavaCodeStyle.PACKAGES_TO_USE_IMPORT_ON_DEMAND);
        assertExternalName(description, "class_count_to_use_import_on_demand", JavaCodeStyle.CLASS_COUNT_TO_USE_IMPORT_ON_DEMAND);
        assertExternalName(description, "doc_add_p_tag_on_empty_lines", JavaCodeStyle.JD_P_AT_EMPTY_LINES);
        assertExternalName(description, "spaces_within_record_header", JavaCodeStyle.SPACE_WITHIN_RECORD_HEADER);
        assertExternalName(description, "replace_sum_lambda_with_method_ref", JavaCodeStyle.REPLACE_SUM);
        assertExternalName(description, "annotation_new_line_in_record_component", JavaCodeStyle.ANNOTATION_NEW_LINE_IN_RECORD_COMPONENT);
        assertExternalName(description, "blank_lines_around_field_with_annotations", JavaCodeStyle.BLANK_LINES_AROUND_FIELD_WITH_ANNOTATIONS);
        assertExternalName(description, "blank_lines_between_record_components", JavaCodeStyle.BLANK_LINES_BETWEEN_RECORD_COMPONENTS);
        assertExternalName(description, "generate_use_type_annotation_before_type", JavaCodeStyle.GENERATE_USE_TYPE_ANNOTATION_BEFORE_TYPE);
        assertExternalName(description, "keep_blank_lines_between_imports", JavaCodeStyle.KEEP_BLANK_LINES_BETWEEN_IMPORTS);
        assertExternalName(
            description,
            "spaces_inside_block_braces_when_body_is_present",
            JavaCodeStyle.SPACES_INSIDE_BLOCK_BRACES_WHEN_BODY_IS_PRESENT
        );
        assertExternalName(
            description,
            "strip_whitespace_from_blank_lines_in_text_blocks",
            JavaCodeStyle.STRIP_WHITESPACE_FROM_BLANK_LINES_IN_TEXT_BLOCKS
        );
        assertExternalName(description, "block_brace_style", StandardCodeStyle.BRACE_STYLE);

        assertThat(JavaCodeStyle.IMPORT_LAYOUT_TABLE.fromText("*, | , javax.**,java.**,|| , @*,$*").getEntries()).containsExactly(
            PackageEntry.ALL_OTHER_IMPORTS_ENTRY,
            PackageEntry.BLANK_LINE_ENTRY,
            new PackageEntry(false, "javax", true),
            new PackageEntry(false, "java", true),
            PackageEntry.BLANK_LINE_ENTRY,
            PackageEntry.BLANK_LINE_ENTRY,
            PackageEntry.ALL_MODULE_IMPORTS,
            PackageEntry.ALL_OTHER_STATIC_IMPORTS_ENTRY
        );
    }

    /**
     * Layouts of older versions tell nothing about the imports of modules.
     */
    @Test
    public void importsOfModulesAreAtTheTopUnlessTold() {
        assertThat(JavaCodeStyle.IMPORT_LAYOUT_TABLE.fromText("*,$*").getEntries()).containsExactly(
            PackageEntry.ALL_MODULE_IMPORTS,
            PackageEntry.ALL_OTHER_IMPORTS_ENTRY,
            PackageEntry.ALL_OTHER_STATIC_IMPORTS_ENTRY
        );
        for (String text : List.of("*,$*", "*,|,@*,|,$*")) {
            assertThat(JavaCodeStyle.IMPORT_LAYOUT_TABLE.toText(JavaCodeStyle.IMPORT_LAYOUT_TABLE.fromText(text))).isEqualTo(text);
        }
        assertThat(JavaCodeStyle.PACKAGES_TO_USE_IMPORT_ON_DEMAND.fromText("java.awt.*").getEntries()).hasSize(1);
    }

    private static void assertExternalName(CodeStyleDescription description, String name, CodeStyleProperty<?> property) {
        assertThat(description.findByExternalName(name)).as(name).isSameAs(property);
    }

    @Test
    public void ownOptionsReachTheFormatter(CodeInsightTestFixture fixture) throws Exception {
        String text = "record Dune(int width, int height){}\nclass Oasis{int f(Object o){return 1;}}\n";
        assertThat(format(fixture, text, values -> {
        })).isEqualTo("""
            record Dune(int width, int height) {
            }

            class Oasis {
                int f(Object o) {
                    return 1;
                }
            }
            """);
        assertThat(format(fixture, text, values -> {
            values.set(JavaCodeStyle.RECORD_COMPONENTS_WRAP, WrapType.ALWAYS);
            values.set(JavaCodeStyle.NEW_LINE_AFTER_LPAREN_IN_RECORD_HEADER, true);
            values.set(JavaCodeStyle.RPAREN_ON_NEW_LINE_IN_RECORD_HEADER, true);
            values.set(StandardCodeStyle.INDENT_SIZE, 2);
            values.set(StandardCodeStyle.CONTINUATION_INDENT_SIZE, 4);
        })).isEqualTo("""
            record Dune(
                int width,
                int height
            ) {
            }

            class Oasis {
              int f(Object o) {
                return 1;
              }
            }
            """);
    }

    @Test
    public void recordComponents(CodeInsightTestFixture fixture) throws Exception {
        String text = "record Dune(@Deprecated @SafeVarargs int width, @Deprecated int height) {\n}\n";
        assertThat(format(fixture, text, values -> values.set(JavaCodeStyle.ANNOTATION_NEW_LINE_IN_RECORD_COMPONENT, true)))
            .as("only for components on lines of their own")
            .isEqualTo(text);
        assertThat(format(fixture, text, values -> {
            values.set(JavaCodeStyle.RECORD_COMPONENTS_WRAP, WrapType.ALWAYS);
            values.set(JavaCodeStyle.NEW_LINE_AFTER_LPAREN_IN_RECORD_HEADER, true);
            values.set(JavaCodeStyle.ANNOTATION_NEW_LINE_IN_RECORD_COMPONENT, true);
            values.set(JavaCodeStyle.BLANK_LINES_BETWEEN_RECORD_COMPONENTS, 1);
        })).isEqualTo("""
            record Dune(
                    @Deprecated
                    @SafeVarargs
                    int width,

                    @Deprecated
                    int height) {
            }
            """);
        assertThat(format(fixture, text, values -> {
            values.set(JavaCodeStyle.RECORD_COMPONENTS_WRAP, WrapType.ALWAYS);
            values.set(JavaCodeStyle.ALIGN_MULTILINE_RECORDS, false);
            values.set(JavaCodeStyle.ANNOTATION_NEW_LINE_IN_RECORD_COMPONENT, true);
        })).as("the first component keeps its indent").isEqualTo("""
            record Dune(@Deprecated
                    @SafeVarargs
                    int width,
                    @Deprecated
                    int height) {
            }
            """);
    }

    @Test
    public void blankLinesAroundFieldsWithAnnotations(CodeInsightTestFixture fixture) throws Exception {
        String text = """
            import org.jspecify.annotations.Nullable;

            class Dune {
                int width;
                @Deprecated
                int height;
                @Nullable String name;
                int depth;
            }
            """;
        assertThat(format(fixture, text, values -> values.set(JavaCodeStyle.BLANK_LINES_AROUND_FIELD_WITH_ANNOTATIONS, 1))).endsWith("""
            class Dune {
                int width;

                @Deprecated
                int height;
                @Nullable
                String name;
                int depth;
            }
            """);

        CodeStyleValues values = JavaCodeStyle.of(new CodeStyleSettings());
        values.set(StandardCodeStyle.BLANK_LINES_AROUND_FIELD, 2);
        assertThat(values.get(JavaCodeStyle.BLANK_LINES_AROUND_FIELD_WITH_ANNOTATIONS)).as("as before there was an own option").isEqualTo(2);
    }

    // the literal makes the injectors run, two of them need modules which are not there in a test
    @Test
    @AllowLogError("consulo.component.internal.NewExtensionPointImpl")
    public void bracesOfOneLineBlocks(CodeInsightTestFixture fixture) throws Exception {
        String text = "class Dune {\n    int f() {return 1;}\n\n    void g() {}\n}\n";
        assertThat(format(fixture, text, values -> values.set(StandardCodeStyle.KEEP_SIMPLE_METHODS_IN_ONE_LINE, true))).isEqualTo(text);
        assertThat(format(fixture, text, values -> {
            values.set(StandardCodeStyle.KEEP_SIMPLE_METHODS_IN_ONE_LINE, true);
            values.set(JavaCodeStyle.SPACES_INSIDE_BLOCK_BRACES_WHEN_BODY_IS_PRESENT, true);
        })).isEqualTo("class Dune {\n    int f() { return 1; }\n\n    void g() {}\n}\n");
    }

    @Test
    @AllowLogError("consulo.component.internal.NewExtensionPointImpl")
    public void blankLinesOfTextBlocks(CodeInsightTestFixture fixture) throws Exception {
        String quotes = "\"\"\"";
        String text = "class Dune {\n    String s = " + quotes + "\n            a\n            \n  \n\n            b  \n            "
            + quotes + ";\n    int i;   \n}\n";
        String formatted = format(fixture, text, values -> values.set(JavaCodeStyle.STRIP_WHITESPACE_FROM_BLANK_LINES_IN_TEXT_BLOCKS, true));
        assertThat(formatted).isEqualTo("class Dune {\n    String s = " + quotes + "\n            a\n\n\n\n            b  \n            "
            + quotes + ";\n    int i;\n}\n");
    }

    @Test
    public void blankLinesBetweenImports(CodeInsightTestFixture fixture) throws Exception {
        String text = "import java.util.List;\n\n\nimport java.util.Map;\n\nclass Dune {\n    Map<String, List<String>> map;\n}\n";
        String expected = text.replace("List;\n\n\n", "List;\n");
        assertThat(format(fixture, text, values -> {
        })).as("the layout has no line there").isEqualTo(expected);
        assertThat(change(fixture, text, values -> {
        }, file -> JavaCodeStyleManager.getInstance(file.getProject()).optimizeImports(file))).isEqualTo(expected);
        assertThat(format(fixture, text, values -> values.set(JavaCodeStyle.KEEP_BLANK_LINES_BETWEEN_IMPORTS, true))).isEqualTo(text);
    }

    @Test
    public void importsOfModulesFollowTheLayout(CodeInsightTestFixture fixture) throws Exception {
        String text = """
            import static java.lang.Math.max;
            import com.example.Tool;
            import module java.sql;
            import module java.base;

            class Dune {
                Tool tool;
                int i = max(1, 2);
            }
            """;
        Consumer<PsiFile> optimize = file -> JavaCodeStyleManager.getInstance(file.getProject()).optimizeImports(file);
        assertThat(change(fixture, text, values -> values.set(
            JavaCodeStyle.IMPORT_LAYOUT_TABLE,
            JavaCodeStyle.IMPORT_LAYOUT_TABLE.fromText("*,|,@*,|,$*")
        ), optimize)).startsWith("""
            import com.example.Tool;

            import module java.base;
            import module java.sql;

            import static java.lang.Math.max;
            """);
        assertThat(change(fixture, text, values -> {
        }, optimize)).startsWith("""
            import module java.base;
            import module java.sql;
            import com.example.Tool;

            import static java.lang.Math.max;
            """);
    }

    @Test
    public void staticImportsAmongTheOthers(CodeInsightTestFixture fixture) throws Exception {
        String text = "import static com.example.Tool.run;\nimport com.example.Work;\n\nclass Dune {\n    Work work = run();\n}\n";
        assertThat(change(
            fixture,
            text,
            values -> values.set(JavaCodeStyle.LAYOUT_STATIC_IMPORTS_SEPARATELY, false),
            file -> JavaCodeStyleManager.getInstance(file.getProject()).optimizeImports(file)
        )).as("no blank line between them").startsWith("import static com.example.Tool.run;\nimport com.example.Work;\n");
    }

    // the JDK of a headless application has no plugin directory with jdk-annotations.jar
    @Test
    @AllowLogError("com.intellij.java.impl.openapi.projectRoots.impl.DefaultJavaSdkTypeImpl")
    public void orderOfModifiers(HeadlessProjects projects) throws Exception {
        String text = """
            import java.lang.annotation.*;

            @Target({ElementType.METHOD, ElementType.TYPE_USE})
            @interface OfType {
            }

            @interface OfMethod {
            }

            class Dune {
                @OfType
                @OfMethod
                final protected String name() {
                    return "";
                }

                @OfType
                protected void clear() {
                }
            }
            """;
        PsiFile file = JavaSourceProject.open(projects, "Dune.java", text, LanguageLevel.JDK_21);
        ReadAction.run(() -> {
            PsiMethod[] methods = ((PsiJavaFile) file).getClasses()[2].getMethods();
            assertThat(sortedModifiers(methods[0], true)).isEqualTo("@OfMethod protected final @OfType");
            assertThat(sortedModifiers(methods[0], false)).isEqualTo("@OfType @OfMethod protected final");
            assertThat(sortedModifiers(methods[1], true)).as("void has no annotations, it is in order").isNull();
        });
    }

    private static @Nullable String sortedModifiers(PsiMethod method, boolean typeAnnotationsAtType) {
        PsiModifierList sorted = ModifierListUtil.createSortedModifierList(method.getModifierList(), false, typeAnnotationsAtType);
        return sorted == null ? null : sorted.getText();
    }

    @Test
    public void importsFollowTheLayout(CodeInsightTestFixture fixture) throws Exception {
        String text = """
            import java.util.List;
            import com.example.Tool;
            import com.example.*;

            class Dune {
                List<Tool> tools;
            }
            """;
        assertThat(change(fixture, text, values -> values.set(
            JavaCodeStyle.IMPORT_LAYOUT_TABLE,
            JavaCodeStyle.IMPORT_LAYOUT_TABLE.fromText("com.example.**,|,*,$*")
        ), file -> JavaCodeStyleManager.getInstance(file.getProject()).optimizeImports(file))).startsWith("""
            import com.example.*;
            import com.example.Tool;

            import java.util.List;
            """);
    }

    /**
     * The templates of the generated methods ask for the options as {@code $settings}.
     */
    @Test
    public void generatedEqualsFollowsTheOptions(CodeInsightTestFixture fixture) throws Exception {
        String text = """
            class Dune {
                private int height;
            }
            """;
        Consumer<PsiFile> generate = file -> {
            PsiClass aClass = ((PsiJavaFile) file).getClasses()[0];
            PsiField[] fields = aClass.getFields();
            new GenerateEqualsHelper(file.getProject(), aClass, fields, fields, fields, true).run();
        };
        assertThat(change(fixture, text, values -> {
        }, generate)).contains("public boolean equals(Object ").contains("int hashCode()").doesNotContain("final ");
        assertThat(change(fixture, text, values -> {
            values.set(JavaCodeStyle.GENERATE_FINAL_PARAMETERS, true);
            values.set(JavaCodeStyle.GENERATE_FINAL_LOCALS, true);
        }, generate)).contains("public boolean equals(final Object ").contains("final Dune ");
    }

    @Test
    public void documentationComments() throws Exception {
        CodeStyleSettings settings = new CodeStyleSettings();
        CodeStyleValues values = JavaCodeStyle.of(settings);
        DocCommentSettings docComments = values.getDescription().getDocCommentSettings(values);
        assertThat(docComments.isDocFormattingEnabled()).isTrue();
        assertThat(docComments.isLeadingAsteriskEnabled()).isTrue();
        assertThat(docComments.isRemoveEmptyTags()).as("they are kept").isFalse();

        docComments.setDocFormattingEnabled(false);
        assertThat(values.get(JavaCodeStyle.ENABLE_JAVADOC_FORMATTING)).isFalse();
        assertThat(settings.getState()).as("only for a moment, never saved").isEqualTo(new CodeStyleSettings().getState());
        docComments.setDocFormattingEnabled(true);
        assertThat(values.get(JavaCodeStyle.ENABLE_JAVADOC_FORMATTING)).isTrue();
    }

    private static CodeStyleSettings load(String xml) throws Exception {
        CodeStyleSettings settings = new CodeStyleSettings();
        settings.loadState(CodeStyleXml.readScheme(JDOMUtil.load(new StringReader(xml))));
        return settings;
    }

    private static String format(CodeInsightTestFixture fixture, String text, Consumer<CodeStyleValues> settings) throws Exception {
        return change(
            fixture,
            text,
            settings,
            file -> CodeStyleManager.getInstance(file.getProject()).reformatText(file, 0, file.getTextLength())
        );
    }

    private static String change(
        CodeInsightTestFixture fixture,
        String text,
        Consumer<CodeStyleValues> settings,
        Consumer<PsiFile> change
    ) throws Exception {
        PsiFile file = fixture.addFileToProject("src/Dune" + System.nanoTime() + ".java", text);
        assertThat(file).isInstanceOf(PsiJavaFile.class);
        change(file, settings, change);
        return ReadAction.compute(() -> {
            Document document = PsiDocumentManager.getInstance(fixture.getProject()).getDocument(file);
            return document.getText();
        });
    }

    private static void change(PsiFile file, Consumer<CodeStyleValues> settings, Consumer<PsiFile> change) throws Exception {
        Project project = file.getProject();
        CodeStyleSettings temporary = new CodeStyleSettings();
        settings.accept(JavaCodeStyle.of(temporary));
        CodeStyleSettingsManager manager = CodeStyleSettingsManager.getInstance(project);
        manager.setTemporarySettings(temporary);
        try {
            WriteAction.run(() -> project.getApplication().getInstance(TransferredWriteActionService.class)
                .runOnEdtWithTransferredWriteActionAndWait(() -> CommandProcessor.getInstance().newCommand()
                    .project(project)
                    .run(() -> change.accept(file))));
        }
        finally {
            manager.dropTemporarySettings();
        }
    }
}
