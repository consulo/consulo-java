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
import com.intellij.java.language.JavaLanguage;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiField;
import com.intellij.java.language.psi.PsiJavaFile;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import consulo.application.ReadAction;
import consulo.application.WriteAction;
import consulo.application.internal.TransferredWriteActionService;
import consulo.document.Document;
import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.StringReader;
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
        assertExternalName(description, "block_brace_style", StandardCodeStyle.BRACE_STYLE);

        assertThat(JavaCodeStyle.IMPORT_LAYOUT_TABLE.fromText("@*, *, | , javax.**,java.**,|| ,$*").getEntries()).containsExactly(
            PackageEntry.ALL_OTHER_IMPORTS_ENTRY,
            PackageEntry.BLANK_LINE_ENTRY,
            new PackageEntry(false, "javax", true),
            new PackageEntry(false, "java", true),
            PackageEntry.BLANK_LINE_ENTRY,
            PackageEntry.BLANK_LINE_ENTRY,
            PackageEntry.ALL_OTHER_STATIC_IMPORTS_ENTRY
        );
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
        Project project = fixture.getProject();
        PsiFile file = fixture.addFileToProject("src/Dune" + System.nanoTime() + ".java", text);
        assertThat(file).isInstanceOf(PsiJavaFile.class);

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
        return ReadAction.compute(() -> {
            Document document = PsiDocumentManager.getInstance(project).getDocument(file);
            return document.getText();
        });
    }
}
