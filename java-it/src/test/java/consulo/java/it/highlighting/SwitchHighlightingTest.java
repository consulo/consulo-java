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
package consulo.java.it.highlighting;

import com.intellij.java.analysis.impl.codeInsight.daemon.impl.analysis.HighlightVisitorImpl;
import com.intellij.java.language.LanguageLevel;
import com.intellij.java.language.projectRoots.JavaSdkType;
import com.intellij.java.language.psi.PsiResolveHelper;
import consulo.application.ReadAction;
import consulo.application.WriteAction;
import consulo.content.bundle.Sdk;
import consulo.content.bundle.SdkTable;
import consulo.it.AllowLogError;
import consulo.it.HeadlessModules;
import consulo.it.HeadlessProjectExtension;
import consulo.it.HeadlessProjects;
import consulo.java.impl.module.extension.JavaMutableModuleExtensionImpl;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.language.editor.rawHighlight.HighlightInfoHolder;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.PsiRecursiveElementWalkingVisitor;
import consulo.localize.LocalizeKey;
import consulo.localize.LocalizeValue;
import consulo.module.Module;
import consulo.module.content.ModuleRootManager;
import consulo.module.content.layer.ModifiableRootModel;
import consulo.project.Project;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs {@link HighlightVisitorImpl} over the fixtures of {@code highlighting/switch/} and compares the reported errors
 * with the {@code <error descr="localize.key">} markup of the fixture.
 * <p>
 * The first line of a fixture may be {@code // LANGUAGE_LEVEL: <LanguageLevel constant>}, {@code JDK_21} by default.
 *
 * @author VISTALL
 */
@ExtendWith(HeadlessProjectExtension.class)
// the JDK of a headless application has no plugin directory with jdk-annotations.jar
@AllowLogError("com.intellij.java.impl.openapi.projectRoots.impl.DefaultJavaSdkTypeImpl")
public class SwitchHighlightingTest {
    private static final Pattern MARKUP = Pattern.compile("<error(?: descr=\"([^\"]*)\")?>|</error>");
    private static final Pattern LANGUAGE_LEVEL = Pattern.compile("^// LANGUAGE_LEVEL: (\\w+)");

    static Stream<String> fixtures() throws Exception {
        try (Stream<Path> list = Files.list(fixtureDirectory())) {
            return list.map(path -> path.getFileName().toString()).filter(name -> name.endsWith(".java")).sorted().toList().stream();
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fixtures")
    public void check(String fileName, HeadlessProjects projects) throws Exception {
        String marked = Files.readString(fixtureDirectory().resolve(fileName), StandardCharsets.UTF_8).replace("\r\n", "\n");

        Matcher levelMatcher = LANGUAGE_LEVEL.matcher(marked);
        LanguageLevel languageLevel = levelMatcher.find() ? LanguageLevel.valueOf(levelMatcher.group(1)) : LanguageLevel.JDK_21;

        List<String> expected = new ArrayList<>();
        String text = stripMarkup(marked, expected);

        PsiFile file = openSource(projects, fileName, text, languageLevel);

        List<String> actual = ReadAction.compute(() -> highlight(file));
        actual.sort(null);
        expected.sort(null);

        assertThat(actual).as(fileName).isEqualTo(expected);
    }

    /**
     * Visits the elements like {@code GeneralHighlightingPass}: children before their parents, the holder cleared after
     * each element, and the parents of an element with an error not visited
     */
    private static List<String> highlight(PsiFile file) {
        HighlightVisitorImpl visitor = new HighlightVisitorImpl(PsiResolveHelper.getInstance(file.getProject()));
        HighlightInfoHolder holder = new HighlightInfoHolder(file, List.of());
        String fileText = file.getText();
        List<String> actual = new ArrayList<>();
        Set<PsiElement> skipParents = new HashSet<>();
        visitor.analyze(file, false, holder, () -> file.accept(new PsiRecursiveElementWalkingVisitor() {
            @Override
            public void visitElement(PsiElement element) {
                super.visitElement(element);
                PsiElement parent = element.getParent();
                if (element != file && element.getFirstChild() != null && skipParents.contains(element)) {
                    skipParents.add(parent);
                    return;
                }
                visitor.visit(element);
                for (int i = 0; i < holder.size(); i++) {
                    HighlightInfo info = holder.get(i);
                    if (info.getSeverity() != HighlightSeverity.ERROR) {
                        continue;
                    }
                    skipParents.add(parent);
                    int start = info.getStartOffset();
                    int end = info.getEndOffset();
                    actual.add(start + ":" + end + " [" + fileText.substring(start, end) + "] " + describe(info.getDescription()));
                }
                holder.clear();
            }
        }));
        return actual;
    }

    /**
     * The headless application loads no localize texts, so a description is compared by its localize key
     */
    private static String describe(LocalizeValue description) {
        return description.getKey().map(LocalizeKey::getKey).orElseGet(description::get);
    }

    /**
     * @return the text without the markup; {@code expected} gets {@code start:end [text] descr} of every marked range
     */
    private static String stripMarkup(String marked, List<String> expected) {
        StringBuilder text = new StringBuilder();
        List<Integer> starts = new ArrayList<>();
        List<String> descriptions = new ArrayList<>();
        Matcher matcher = MARKUP.matcher(marked);
        int last = 0;
        while (matcher.find()) {
            text.append(marked, last, matcher.start());
            last = matcher.end();
            if (matcher.group().startsWith("<error")) {
                starts.add(text.length());
                descriptions.add(matcher.group(1) == null ? "" : unescape(matcher.group(1)));
            }
            else {
                int start = starts.removeLast();
                String description = descriptions.removeLast();
                expected.add(start + ":" + text.length() + " [" + text.substring(start) + "] " + description);
            }
        }
        text.append(marked.substring(last));
        return text.toString();
    }

    private static String unescape(String description) {
        return description.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&");
    }

    private static PsiFile openSource(HeadlessProjects projects, String fileName, String text, LanguageLevel languageLevel)
        throws Exception {
        Path directory = projects.newDirectory();
        Path srcDirectory = Files.createDirectories(directory.resolve("src"));
        Files.writeString(srcDirectory.resolve(fileName), text, StandardCharsets.UTF_8);

        Project project = projects.open(directory);

        VirtualFile root = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(directory);
        assertThat(root).isNotNull();
        VirtualFile srcRoot = root.findChild("src");
        assertThat(srcRoot).isNotNull();

        Module module = HeadlessModules.createModule(project, "main", root);
        HeadlessModules.addSourceRoot(module, srcRoot);

        WriteAction.run(() -> {
            Sdk jdk = JavaSdkType.getDefaultJavaSdkType().createJdk("jdk", System.getProperty("java.home"));
            SdkTable.getInstance().addSdk(jdk);

            ModifiableRootModel rootModel = ModuleRootManager.getInstance(module).getModifiableModel();
            JavaMutableModuleExtensionImpl java = rootModel.getExtensionWithoutCheck("java");
            assertThat(java).as("java extension").isNotNull();
            java.setEnabled(true);
            java.getInheritableSdk().set(null, jdk);
            java.getInheritableLanguageLevel().set(null, languageLevel);
            // only the module settings UI adds the entry of the extension SDK, without it the JDK is not in the classpath
            rootModel.addModuleExtensionSdkEntry(java);
            rootModel.commit();
        });

        HeadlessProjects.awaitIdle(project);

        VirtualFile file = srcRoot.findChild(fileName);
        assertThat(file).isNotNull();
        PsiFile psiFile = ReadAction.compute(() -> PsiManager.getInstance(project).findFile(file));
        assertThat(psiFile).isNotNull();
        return psiFile;
    }

    private static Path fixtureDirectory() {
        // surefire runs with the module directory as the working directory
        Path directory = Path.of("").toAbsolutePath().resolve("src/test/resources/highlighting/switch");
        assertThat(directory).isDirectory();
        return directory;
    }
}
