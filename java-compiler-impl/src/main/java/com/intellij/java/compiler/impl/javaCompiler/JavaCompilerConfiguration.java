package com.intellij.java.compiler.impl.javaCompiler;

import com.intellij.java.compiler.impl.javaCompiler.annotationProcessing.ProcessorConfigProfile;
import com.intellij.java.compiler.impl.javaCompiler.annotationProcessing.impl.ProcessorConfigProfileImpl;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.java.language.module.extension.JavaModuleExtension;
import consulo.language.util.ModuleUtilCore;
import consulo.module.Module;
import consulo.module.ModuleManager;
import consulo.project.Project;
import consulo.util.io.FileUtil;
import consulo.util.lang.StringUtil;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.*;

@Singleton
@State(name = "JavaCompilerConfiguration", storages = @Storage("compiler"))
@ServiceAPI(ComponentScope.PROJECT)
@ServiceImpl
public class JavaCompilerConfiguration implements PersistentStateComponent<JavaCompilerConfigurationState> {
    public static JavaCompilerConfiguration getInstance(Project project) {
        return project.getInstance(JavaCompilerConfiguration.class);
    }

    public static final String DEFAULT_COMPILER = "JavacCompiler";

    private final Project myProject;

    private BackendCompiler myBackendCompiler;

    private final ProcessorConfigProfile myDefaultProcessorsProfile = new ProcessorConfigProfileImpl("Default");
    private final List<ProcessorConfigProfile> myModuleProcessorProfiles = new ArrayList<>();

    // the map is calculated by module processor profiles list for faster access to module settings
    private Map<Module, ProcessorConfigProfile> myProcessorsProfilesMap = null;
    private boolean myAddNotNullAssertions;

    @Inject
    public JavaCompilerConfiguration(Project project) {
        myProject = project;
    }

    @Nullable
    @RequiredReadAction
    public String getBytecodeTargetLevel(Module module) {
        JavaModuleExtension extension = ModuleUtilCore.getExtension(module, JavaModuleExtension.class);
        if (extension != null) {
            String bytecodeVersion = extension.getBytecodeVersion();
            if (bytecodeVersion != null) {
                return StringUtil.nullize(bytecodeVersion);
            }
        }
        return null;
    }

    public BackendCompiler getActiveCompiler() {
        if (myBackendCompiler == null) {
            myBackendCompiler = findCompiler(DEFAULT_COMPILER);
        }
        return myBackendCompiler;
    }

    public void setActiveCompiler(BackendCompiler key) {
        myBackendCompiler = key;
    }

    @Nullable
    public BackendCompiler findCompiler(String className) {
        for (BackendCompiler backendCompiler : BackendCompiler.EP_NAME.getExtensionList(myProject)) {
            if (className.equals(backendCompiler.getClass().getSimpleName())) {
                return backendCompiler;
            }
        }
        return null;
    }

    @Override
    public JavaCompilerConfigurationState getState() {
        JavaCompilerConfigurationState state = new JavaCompilerConfigurationState();
        state.compiler = myBackendCompiler == null ? DEFAULT_COMPILER : myBackendCompiler.getClass().getSimpleName();
        state.addNotNullAssertions = myAddNotNullAssertions;

        List<JavaCompilerConfigurationState.Profile> profiles = state.profiles;
        profiles.add(toState(myDefaultProcessorsProfile, true));
        for (ProcessorConfigProfile profile : myModuleProcessorProfiles) {
            profiles.add(toState(profile, false));
        }
        return state;
    }

    @Override
    public void loadState(JavaCompilerConfigurationState state) {
        myBackendCompiler = findCompiler(state.compiler);
        myAddNotNullAssertions = state.addNotNullAssertions;

        myModuleProcessorProfiles.clear();
        myProcessorsProfilesMap = null;

        for (JavaCompilerConfigurationState.Profile profileState : state.profiles) {
            if (profileState.isDefault) {
                fromState(profileState, myDefaultProcessorsProfile);
            }
            else {
                ProcessorConfigProfile profile = new ProcessorConfigProfileImpl("");
                fromState(profileState, profile);
                myModuleProcessorProfiles.add(profile);
            }
        }
    }

    private static JavaCompilerConfigurationState.Profile toState(ProcessorConfigProfile profile, boolean isDefault) {
        JavaCompilerConfigurationState.Profile state = new JavaCompilerConfigurationState.Profile();
        state.isDefault = isDefault;
        state.name = profile.getName();
        state.enabled = profile.isEnabled();

        String srcDirName = profile.getGeneratedSourcesDirectoryName(false);
        if (!ProcessorConfigProfile.DEFAULT_PRODUCTION_DIR_NAME.equals(srcDirName)) {
            state.sourceOutputDir = new JavaCompilerConfigurationState.SourceOutputDir();
            state.sourceOutputDir.name = srcDirName;
        }

        String testSrcDirName = profile.getGeneratedSourcesDirectoryName(true);
        if (!ProcessorConfigProfile.DEFAULT_TESTS_DIR_NAME.equals(testSrcDirName)) {
            state.sourceTestOutputDir = new JavaCompilerConfigurationState.SourceTestOutputDir();
            state.sourceTestOutputDir.name = testSrcDirName;
        }

        if (profile.isOutputRelativeToContentRoot()) {
            state.outputRelativeToContentRoot = new JavaCompilerConfigurationState.OutputRelativeToContentRoot();
            state.outputRelativeToContentRoot.value = true;
        }

        Map<String, String> options = profile.getProcessorOptions();
        for (String key : sorted(options.keySet())) {
            state.options.put(key, options.get(key));
        }

        state.processors.addAll(sorted(profile.getProcessors()));

        state.processorPath.useClasspath = profile.isObtainProcessorsFromClasspath();
        String path = profile.getProcessorPath();
        if (!StringUtil.isEmpty(path)) {
            for (String entry : StringUtil.split(path, File.pathSeparator)) {
                state.processorPath.entries.add(FileUtil.toSystemIndependentName(entry));
            }
        }

        state.modules.addAll(sorted(profile.getModuleNames()));
        return state;
    }

    private static void fromState(JavaCompilerConfigurationState.Profile state, ProcessorConfigProfile profile) {
        profile.setName(state.name);
        profile.setEnabled(state.enabled);

        profile.setGeneratedSourcesDirectoryName(state.sourceOutputDir != null ? state.sourceOutputDir.name : null, false);
        profile.setGeneratedSourcesDirectoryName(state.sourceTestOutputDir != null ? state.sourceTestOutputDir.name : null, true);
        profile.setOutputRelativeToContentRoot(state.outputRelativeToContentRoot != null && state.outputRelativeToContentRoot.value);

        profile.clearProcessorOptions();
        for (Map.Entry<String, String> entry : state.options.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            if (!StringUtil.isEmptyOrSpaces(key) && value != null) {
                profile.setOption(key, value);
            }
        }

        profile.clearProcessors();
        for (String name : state.processors) {
            if (!StringUtil.isEmptyOrSpaces(name)) {
                profile.addProcessor(name);
            }
        }

        profile.setObtainProcessorsFromClasspath(state.processorPath.useClasspath);
        StringBuilder pathBuilder = new StringBuilder();
        for (String path : state.processorPath.entries) {
            if (!StringUtil.isEmptyOrSpaces(path)) {
                if (!pathBuilder.isEmpty()) {
                    pathBuilder.append(File.pathSeparator);
                }
                pathBuilder.append(FileUtil.toSystemDependentName(path));
            }
        }
        profile.setProcessorPath(pathBuilder.toString());

        profile.clearModuleNames();
        for (String name : state.modules) {
            if (!StringUtil.isEmptyOrSpaces(name)) {
                profile.addModuleName(name);
            }
        }
    }

    private static List<String> sorted(Collection<String> values) {
        List<String> result = new ArrayList<>(values);
        result.sort(String.CASE_INSENSITIVE_ORDER);
        return result;
    }

    @RequiredReadAction
    public ProcessorConfigProfile getAnnotationProcessingConfiguration(Module module) {
        Map<Module, ProcessorConfigProfile> map = myProcessorsProfilesMap;
        if (map == null) {
            map = new HashMap<>();
            Map<String, Module> namesMap = new HashMap<>();
            for (Module m : ModuleManager.getInstance(module.getProject()).getModules()) {
                namesMap.put(m.getName(), m);
            }
            if (!namesMap.isEmpty()) {
                for (ProcessorConfigProfile profile : myModuleProcessorProfiles) {
                    for (String name : profile.getModuleNames()) {
                        Module mod = namesMap.get(name);
                        if (mod != null) {
                            map.put(mod, profile);
                        }
                    }
                }
            }
            myProcessorsProfilesMap = map;
        }
        ProcessorConfigProfile profile = map.get(module);
        return profile != null ? profile : myDefaultProcessorsProfile;
    }

    public ProcessorConfigProfile getDefaultProcessorProfile() {
        return myDefaultProcessorsProfile;
    }

    public List<ProcessorConfigProfile> getModuleProcessorProfiles() {
        return myModuleProcessorProfiles;
    }

    public void setDefaultProcessorProfile(ProcessorConfigProfile profile) {
        myDefaultProcessorsProfile.initFrom(profile);
    }

    public void setModuleProcessorProfiles(Collection<ProcessorConfigProfile> moduleProfiles) {
        myModuleProcessorProfiles.clear();
        myModuleProcessorProfiles.addAll(moduleProfiles);
        myProcessorsProfilesMap = null;
    }

    public boolean isAnnotationProcessorsEnabled() {
        if (myDefaultProcessorsProfile.isEnabled()) {
            return true;
        }
        for (ProcessorConfigProfile profile : myModuleProcessorProfiles) {
            if (profile.isEnabled()) {
                return true;
            }
        }
        return false;
    }

    public void removeModuleProcessorProfile(ProcessorConfigProfile profile) {
        myModuleProcessorProfiles.remove(profile);
        myProcessorsProfilesMap = null; // clear cache
    }

    public void addModuleProcessorProfile(ProcessorConfigProfile profile) {
        myModuleProcessorProfiles.add(profile);
        myProcessorsProfilesMap = null; // clear cache
    }

    @Nullable
    public ProcessorConfigProfile findModuleProcessorProfile(String name) {
        for (ProcessorConfigProfile profile : myModuleProcessorProfiles) {
            if (name.equals(profile.getName())) {
                return profile;
            }
        }

        return null;
    }

    public void setAddNotNullAssertions(boolean addNotNullAssertions) {
        myAddNotNullAssertions = addNotNullAssertions;
    }

    public boolean isAddNotNullAssertions() {
        return myAddNotNullAssertions;
    }
}
