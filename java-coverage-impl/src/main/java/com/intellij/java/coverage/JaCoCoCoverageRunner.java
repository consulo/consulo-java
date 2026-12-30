package com.intellij.java.coverage;

import com.intellij.java.coverage.data.AgentCoverageProjectData;
import com.intellij.rt.coverage.data.ClassData;
import com.intellij.rt.coverage.data.LineCoverage;
import com.intellij.rt.coverage.data.LineData;
import com.intellij.rt.coverage.data.ProjectData;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.compiler.ModuleCompilerPathsManager;
import consulo.container.plugin.PluginManager;
import consulo.execution.coverage.BaseCoverageSuite;
import consulo.execution.coverage.CoverageSuite;
import consulo.execution.coverage.data.CoverageProjectData;
import consulo.java.coverage.localize.JavaCoverageLocalize;
import consulo.java.execution.configurations.OwnJavaParameters;
import consulo.language.content.ProductionContentFolderTypeProvider;
import consulo.language.content.TestContentFolderTypeProvider;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.module.Module;
import consulo.module.ModuleManager;
import consulo.project.Project;
import consulo.project.ui.notification.NotificationGroup;
import consulo.project.ui.notification.NotificationService;
import org.jacoco.core.analysis.Analyzer;
import org.jacoco.core.analysis.IClassCoverage;
import org.jacoco.core.analysis.ICounter;
import org.jacoco.core.analysis.ILine;
import org.jacoco.core.analysis.IMethodCoverage;
import org.jacoco.core.data.ExecutionDataStore;
import org.jacoco.core.tools.ExecFileLoader;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * @author anna
 * @since 2008-05-20
 */
@ExtensionImpl
public class JaCoCoCoverageRunner extends JavaCoverageRunner {
    private static final Logger LOG = Logger.getInstance(JaCoCoCoverageRunner.class);

    @Override
    @RequiredReadAction
    public CoverageProjectData loadCoverageData(File sessionDataFile, @Nullable CoverageSuite baseCoverageSuite) {
        ProjectData data = new ProjectData();
        Project project = baseCoverageSuite instanceof BaseCoverageSuite ? baseCoverageSuite.getProject() : null;
        if (project != null) {
            try {
                loadExecutionData(sessionDataFile, data, project);
            }
            catch (IOException e) {
                LOG.warn("Cannot load " + sessionDataFile, e);
                notifyWarning(project, JavaCoverageLocalize.coverageErrorJacocoReportCorrupted(sessionDataFile.getPath()));
            }
        }
        return new AgentCoverageProjectData(data);
    }

    @RequiredReadAction
    private static void loadExecutionData(File sessionDataFile, ProjectData data, Project project) throws IOException {
        ExecFileLoader loader = new ExecFileLoader();
        loader.load(sessionDataFile);
        ExecutionDataStore executionDataStore = loader.getExecutionDataStore();

        Map<String, IClassCoverage> classes = new LinkedHashMap<>();
        Analyzer analyzer = new Analyzer(
            executionDataStore,
            classCoverage -> classes.merge(
                classCoverage.getName(),
                classCoverage,
                // modules may hold different classes with one name - the executed one wins
                (first, second) -> executionDataStore.get(first.getId()) == null && executionDataStore.get(second.getId()) != null
                    ? second
                    : first
            )
        );

        int failedClasses = 0;
        for (Module module : ModuleManager.getInstance(project).getModules()) {
            ModuleCompilerPathsManager compilerPathsManager = ModuleCompilerPathsManager.getInstance(module);
            failedClasses += analyzeClasses(
                analyzer,
                compilerPathsManager.getCompilerOutputPath(ProductionContentFolderTypeProvider.getInstance())
            );
            failedClasses += analyzeClasses(
                analyzer,
                compilerPathsManager.getCompilerOutputPath(TestContentFolderTypeProvider.getInstance())
            );
        }
        if (failedClasses > 0) {
            notifyWarning(project, JavaCoverageLocalize.coverageErrorJacocoClassesNotAnalyzed(failedClasses));
        }

        for (IClassCoverage classCoverage : classes.values()) {
            loadClass(data, classCoverage);
        }
    }

    /**
     * @return count of the classes which cannot be analyzed, one such class does not stop the others
     */
    private static int analyzeClasses(Analyzer analyzer, @Nullable Path outputPath) throws IOException {
        if (outputPath == null || !Files.isDirectory(outputPath)) {
            return 0;
        }

        List<Path> classFiles;
        try (Stream<Path> files = Files.walk(outputPath)) {
            classFiles = files.filter(file -> file.toString().endsWith(".class")).toList();
        }

        int failedClasses = 0;
        for (Path classFile : classFiles) {
            try {
                analyzer.analyzeClass(Files.readAllBytes(classFile), classFile.toString());
            }
            catch (IOException e) {
                LOG.warn("Cannot analyze " + classFile, e);
                failedClasses++;
            }
        }
        return failedClasses;
    }

    static void loadClass(ProjectData data, IClassCoverage classCoverage) {
        // no line numbers in the class file
        if (classCoverage.getLastLine() < 0) {
            return;
        }

        ClassData classData = data.getOrCreateClassData(classCoverage.getName().replace('/', '.'));
        classData.setSource(classCoverage.getSourceFileName());
        LineData[] lines = new LineData[classCoverage.getLastLine() + 1];
        for (IMethodCoverage method : classCoverage.getMethods()) {
            if (method.getFirstLine() < 0) {
                continue;
            }
            String signature = method.getName() + method.getDesc();
            for (int i = method.getFirstLine(); i <= method.getLastLine(); i++) {
                ILine line = method.getLine(i);
                int status = line.getStatus();
                if (status == ICounter.EMPTY) {
                    continue;
                }

                LineData lineData = new LineData(i, signature);
                lineData.setStatus(switch (status) {
                    case ICounter.FULLY_COVERED -> LineCoverage.FULL;
                    case ICounter.PARTLY_COVERED -> LineCoverage.PARTIAL;
                    default -> LineCoverage.NONE;
                });
                lineData.setHits(status == ICounter.NOT_COVERED ? 0 : 1);
                addBranches(lineData, line.getBranchCounter());
                classData.registerMethodSignature(lineData);
                lines[i] = lineData;
            }
        }
        classData.setLines(lines);
    }

    /**
     * JaCoCo only counts the branches of a line, they are stored as one switch.
     */
    private static void addBranches(LineData lineData, ICounter branchCounter) {
        int total = branchCounter.getTotalCount();
        if (total == 0) {
            return;
        }
        int[] keys = new int[total];
        Arrays.setAll(keys, key -> key);
        int[] hits = new int[total];
        Arrays.fill(hits, 0, branchCounter.getCoveredCount(), 1);

        lineData.setSwitchHits(0, keys, hits);
        lineData.fillArrays();
    }

    private static void notifyWarning(Project project, LocalizeValue message) {
        NotificationService.getInstance()
            .newWarn(NotificationGroup.balloonGroup("Coverage"))
            .title(JavaCoverageLocalize.coverageErrorLoadingReport())
            .content(message)
            .notify(project);
    }

    @Override
    public void appendCoverageArgument(
        String sessionDataFilePath,
        String[] patterns,
        OwnJavaParameters javaParameters,
        boolean collectLineInfo,
        boolean isSampling
    ) {
        File agentFile = new File(PluginManager.getPluginPath(JaCoCoCoverageRunner.class), "coverage/jacoco/jacocoagent.jar");

        StringBuilder argument = new StringBuilder("-javaagent:");
        String parentPath = handleSpacesInPath(agentFile);
        argument.append(parentPath).append(File.separator).append(agentFile.getName());
        argument.append("=");
        argument.append("destfile=").append(sessionDataFilePath);
        argument.append(",append=false");
        javaParameters.getVMParametersList().add(argument.toString());
    }


    @Override
    public String getPresentableName() {
        return "JaCoCo";
    }

    @Override
    public String getId() {
        return "jacoco";
    }

    @Override
    public String getDataFileExtension() {
        return "exec";
    }

    @Override
    public boolean isCoverageByTestApplicable() {
        return false;
    }
}
