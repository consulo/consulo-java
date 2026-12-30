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
package consulo.java.it.coverage;

import com.intellij.java.coverage.IDEACoverageRunner;
import com.intellij.java.coverage.JaCoCoCoverageRunner;
import com.intellij.java.coverage.JavaCoverageAnnotator;
import com.intellij.java.coverage.JavaCoverageEngine;
import com.intellij.java.coverage.JavaCoverageRunner;
import com.intellij.java.coverage.PackageAnnotator;
import com.intellij.java.language.LanguageLevel;
import com.intellij.java.language.psi.JavaPsiFacade;
import com.intellij.java.language.psi.PsiJavaPackage;
import com.intellij.rt.coverage.main.CoveragePremain;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.codeEditor.Editor;
import consulo.compiler.ModuleCompilerPathsManager;
import consulo.document.Document;
import consulo.execution.coverage.CoverageDataManager;
import consulo.execution.coverage.CoverageEngine;
import consulo.execution.coverage.CoverageRunner;
import consulo.execution.coverage.CoverageSuite;
import consulo.execution.coverage.CoverageSuitesBundle;
import consulo.execution.coverage.CoverageViewManager;
import consulo.execution.coverage.DefaultCoverageFileProvider;
import consulo.execution.coverage.data.BranchCoverage;
import consulo.execution.coverage.data.CoverageLine;
import consulo.execution.coverage.data.CoverageUnit;
import consulo.execution.coverage.view.CoverageViewColumn;
import consulo.execution.coverage.view.CoverageViewExtension;
import consulo.it.AllowLogError;
import consulo.it.HeadlessProjectExtension;
import consulo.it.HeadlessProjects;
import consulo.it.HeadlessUIThread;
import consulo.java.it.JavaSourceProject;
import consulo.language.content.ProductionContentFolderTypeProvider;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiNamedElement;
import consulo.module.Module;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import javax.tools.ToolProvider;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs a class compiled by the JDK of the test under both agents, and reads the recorded data through the engine.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
@ExtendWith(HeadlessProjectExtension.class)
// the JDK of a headless application has no plugin directory with jdk-annotations.jar
@AllowLogError("com.intellij.java.impl.openapi.projectRoots.impl.DefaultJavaSdkTypeImpl")
public class JavaCoverageTest {
    private static final String TEXT = """
        public class Demo {
            static int oneLine(int a) { return a > 0 ? 1 : 2; }

            static String check(int a) {
                if (a > 0) {
                    return "positive";
                }
                return "other";
            }

            static int select(int a) {
                switch (a) {
                    case 1:
                        return 10;
                    case 5:
                        return 50;
                    default:
                        return 0;
                }
            }

            static void notCalled() {
                System.out.println("never");
            }

            public static void main(String[] args) {
                oneLine(1);
                check(1);
                select(5);
            }
        }
        """;

    // a headless application answers the keys of the messages
    private static final String HITS = "consulo.execution.coverage.ExecutionCoverageLocalize@hits.title";
    private static final String BRANCHES = "consulo.java.coverage.JavaCoverageLocalize@coverage.report.branches";

    private record Result(Map<Integer, String> lines, String classInfo, String packageInfo, Map<Integer, String> reports, Map<Integer, String> branches,
                          List<String> window) {
    }

    @Test
    public void jacoco(HeadlessProjects projects) throws Exception {
        Path agent = Path.of("../plugin/src/main/dist/coverage/jacoco/jacocoagent.jar").toRealPath();

        check(projects, JaCoCoCoverageRunner.class, dataFile -> "-javaagent:" + agent + "=destfile=" + dataFile + ",append=false", Map.of(
            5, HITS + "\n" + BRANCHES,
            6, HITS,
            12, HITS + "\n" + BRANCHES,
            23, HITS
        ), Map.of(2, "1 of 2", 5, "1 of 2", 12, "1 of 3"), true);
    }

    @Test
    public void internalAgent(HeadlessProjects projects) throws Exception {
        Path agent = Path.of(CoveragePremain.class.getProtectionDomain().getCodeSource().getLocation().toURI());

        check(projects, IDEACoverageRunner.class, dataFile -> {
            Path arguments = Files.writeString(
                dataFile.resolveSibling("arguments"),
                String.join("\n", dataFile.toString(), "false", "false", "false", "false", "Demo.*") + "\n"
            );
            return "-javaagent:" + agent + "=" + arguments;
        }, Map.of(
            5, HITS + "\n    a > 0\n        true hits: 1\n        false hits: 0\n",
            6, HITS + "\n",
            12, HITS + "\n    a\n        case 1: 0\n        case 5: 1\n        default: 0\n",
            23, HITS + "\n"
        ), Map.of(2, "1 of 2", 5, "1 of 2", 12, "1 of 2"), false);
    }

    private interface AgentArgument {
        String create(Path dataFile) throws Exception;
    }

    private static void check(
        HeadlessProjects projects,
        Class<? extends JavaCoverageRunner> runnerClass,
        AgentArgument agentArgument,
        Map<Integer, String> expectedReports,
        Map<Integer, String> expectedBranches,
        boolean countsClosingBraces
    ) throws Exception {
        PsiFile file = JavaSourceProject.open(projects, "Demo.java", TEXT, LanguageLevel.HIGHEST);
        Path source = file.getVirtualFile().toNioPath();
        Path output = Files.createDirectories(source.getParent().resolveSibling("out"));
        assertThat(ToolProvider.getSystemJavaCompiler().run(null, null, null, "-g", "-d", output.toString(), source.toString())).isZero();

        Path dataFile = output.resolveSibling("demo.data");
        Process process = new ProcessBuilder(
            Path.of(System.getProperty("java.home"), "bin", "java").toString(),
            agentArgument.create(dataFile),
            "-cp",
            output.toString(),
            "Demo"
        ).inheritIO().start();
        assertThat(process.waitFor(1, TimeUnit.MINUTES)).isTrue();
        assertThat(process.exitValue()).isZero();
        assertThat(dataFile).exists();

        Result result = load(file, output, dataFile, runnerClass, expectedReports.keySet().stream().sorted().toList());

        Map<Integer, String> expectedLines = new TreeMap<>(Map.ofEntries(
            Map.entry(1, "NOT_COVERED"),
            Map.entry(2, "PARTIALLY_COVERED"),
            Map.entry(5, "PARTIALLY_COVERED"),
            Map.entry(6, "COVERED"),
            Map.entry(8, "NOT_COVERED"),
            Map.entry(12, "PARTIALLY_COVERED"),
            Map.entry(14, "NOT_COVERED"),
            Map.entry(16, "COVERED"),
            Map.entry(18, "NOT_COVERED"),
            Map.entry(23, "NOT_COVERED"),
            Map.entry(27, "COVERED"),
            Map.entry(28, "COVERED"),
            Map.entry(29, "COVERED")
        ));
        if (countsClosingBraces) {
            expectedLines.put(24, "NOT_COVERED");
            expectedLines.put(30, "COVERED");
        }
        assertThat(result.lines()).isEqualTo(expectedLines);

        String info = "classes 1/1, methods 4/6, lines " + (countsClosingBraces ? "9/15" : "8/13");
        assertThat(result.classInfo()).isEqualTo("Demo: " + info);
        assertThat(result.packageInfo()).isEqualTo(info);
        assertThat(result.branches()).isEqualTo(new TreeMap<>(expectedBranches));
        assertThat(result.window()).containsExactly(
            "null: 100% (1/1), 66% (4/6), " + (countsClosingBraces ? "60% (9/15)" : "61% (8/13)"),
            "Demo: 100% (1/1), 66% (4/6), " + (countsClosingBraces ? "60% (9/15)" : "61% (8/13)")
        );
        assertThat(result.reports()).isEqualTo(new TreeMap<>(expectedReports));
    }

    private static Result load(
        PsiFile file,
        Path output,
        Path dataFile,
        Class<? extends JavaCoverageRunner> runnerClass,
        List<Integer> reportLines
    ) throws Exception {
        Project project = file.getProject();
        Module module = ReadAction.compute(file::getModule);
        ModuleCompilerPathsManager pathsManager = ModuleCompilerPathsManager.getInstance(module);
        pathsManager.setInheritedCompilerOutput(false);
        pathsManager.setCompilerOutputUrl(ProductionContentFolderTypeProvider.getInstance(), VirtualFileUtil.pathToUrl(output.toString()));

        JavaCoverageEngine engine = Application.get().getExtensionPoint(CoverageEngine.class).findExtensionOrFail(JavaCoverageEngine.class);
        CoverageSuite suite = engine.createCoverageSuite(
            CoverageRunner.getInstance(runnerClass),
            "demo",
            new DefaultCoverageFileProvider(dataFile.toFile()),
            null,
            System.currentTimeMillis(),
            null,
            false,
            true,
            false,
            project
        );
        CoverageSuitesBundle bundle = new CoverageSuitesBundle(suite);
        // choosing it would open the tool window
        CoverageDataManager manager = CoverageDataManager.getInstance(project);
        Field currentBundle = manager.getClass().getDeclaredField("myCurrentSuitesBundle");
        currentBundle.setAccessible(true);
        currentBundle.set(manager, bundle);

        Map<Integer, String> lines = new TreeMap<>();
        Map<Integer, String> branches = new TreeMap<>();
        CoverageUnit unit = bundle.getCoverageData().getUnit("Demo");
        assertThat(unit).isNotNull();
        for (CoverageLine line : unit.getLines()) {
            if (line != null) {
                lines.put(line.getLineNumber(), line.getStatus().name());

                int total = 0;
                int covered = 0;
                for (BranchCoverage branch : line.getBranches()) {
                    for (int outcome = 0; outcome < branch.getOutcomeCount(); outcome++) {
                        total++;
                        if (branch.getHits(outcome) > 0) {
                            covered++;
                        }
                    }
                }
                if (total > 0) {
                    branches.put(line.getLineNumber(), covered + " of " + total);
                }
            }
        }

        List<String> classInfos = new ArrayList<>();
        Map<String, String> packageInfos = new HashMap<>();
        PsiJavaPackage rootPackage = ReadAction.compute(() -> JavaPsiFacade.getInstance(project).findPackage(""));
        new PackageAnnotator(rootPackage).annotate(bundle, new PackageAnnotator.Annotator() {
            @Override
            public void annotateSourceDirectory(VirtualFile directory, PackageAnnotator.PackageCoverageInfo info, Module module) {
            }

            @Override
            public void annotateTestDirectory(VirtualFile directory, PackageAnnotator.PackageCoverageInfo info, Module module) {
            }

            @Override
            public void annotatePackage(String name, PackageAnnotator.PackageCoverageInfo info) {
                packageInfos.put(name, "classes " + info.coveredClassCount + "/" + info.totalClassCount
                    + ", methods " + info.coveredMethodCount + "/" + info.totalMethodCount
                    + ", lines " + info.coveredLineCount + "/" + info.totalLineCount);
            }

            @Override
            public void annotatePackage(String name, PackageAnnotator.PackageCoverageInfo info, boolean flatten) {
            }

            @Override
            public void annotateClass(String name, PackageAnnotator.ClassCoverageInfo info) {
                classInfos.add(name + ": classes " + info.coveredClassCount + "/" + info.totalClassCount
                    + ", methods " + info.coveredMethodCount + "/" + info.totalMethodCount
                    + ", lines " + (info.fullyCoveredLineCount + info.partiallyCoveredLineCount) + "/" + info.totalLineCount);
            }
        });

        Editor editor = (Editor) Proxy.newProxyInstance(
            JavaCoverageTest.class.getClassLoader(),
            new Class[]{Editor.class},
            (proxy, method, args) -> method.getName().equals("getProject") ? project : null
        );
        Map<Integer, String> reports = new TreeMap<>();
        for (int line : reportLines) {
            reports.put(line, ReadAction.compute(() -> {
                Document document = file.getViewProvider().getDocument();
                return engine.generateBriefReport(
                    editor,
                    file,
                    line - 1,
                    document.getLineStartOffset(line - 1),
                    document.getLineEndOffset(line - 1),
                    unit.getLine(line)
                ).get();
            }));
        }
        return new Result(lines, String.join("; ", classInfos), packageInfos.get(""), reports, branches, readWindow(engine, bundle, manager));
    }

    /**
     * @return the values of the columns for the root of the coverage window, and for what is below it
     */
    private static List<String> readWindow(JavaCoverageEngine engine, CoverageSuitesBundle bundle, CoverageDataManager manager)
        throws Exception {
        Project project = bundle.getSuites()[0].getProject();
        JavaCoverageAnnotator annotator = JavaCoverageAnnotator.getInstance(project);
        HeadlessUIThread.run(() -> annotator.renewCoverageData(bundle, manager));
        long end = System.nanoTime() + TimeUnit.MINUTES.toNanos(1);
        while (annotator.getClassCoverageInfo("Demo") == null && System.nanoTime() < end) {
            Thread.sleep(50);
        }
        HeadlessProjects.awaitIdle(project);

        return ReadAction.compute(() -> {
            CoverageViewExtension extension = engine.createCoverageViewExtension(project, bundle, new CoverageViewManager.StateBean());
            AbstractTreeNode<?> root = extension.createRootNode();
            List<AbstractTreeNode> nodes = new ArrayList<>();
            nodes.add(root);
            nodes.addAll(root.getChildren());

            List<String> rows = new ArrayList<>();
            for (AbstractTreeNode node : nodes) {
                List<String> values = new ArrayList<>();
                for (CoverageViewColumn column : extension.createColumns()) {
                    values.add(String.valueOf(column.getValue(node)));
                }
                rows.add(((PsiNamedElement) node.getValue()).getName() + ": " + String.join(", ", values));
            }
            return rows;
        });
    }
}
