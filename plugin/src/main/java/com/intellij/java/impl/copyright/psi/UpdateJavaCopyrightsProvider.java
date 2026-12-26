package com.intellij.java.impl.copyright.psi;

import com.intellij.java.language.impl.JavaFileType;
import consulo.annotation.component.ExtensionImpl;
import consulo.language.copyright.UpdateCopyrightsProvider;
import consulo.language.copyright.UpdatePsiFileCopyright;
import consulo.language.copyright.config.CopyrightFileConfig;
import consulo.language.copyright.config.CopyrightProfile;
import consulo.language.copyright.localize.LanguageCopyrightLocalize;
import consulo.language.copyright.ui.TemplateCommentPanel;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.virtualFileSystem.fileType.FileType;

import java.util.List;

@ExtensionImpl
public class UpdateJavaCopyrightsProvider extends UpdateCopyrightsProvider<CopyrightFileConfig> {
  @Override
  public FileType getFileType() {
    return JavaFileType.INSTANCE;
  }

  @Override
  public UpdatePsiFileCopyright<CopyrightFileConfig> createInstance(PsiFile file, CopyrightProfile copyrightProfile) {
    return new UpdateJavaFileCopyright(file, copyrightProfile);
  }

  @Override
  public CopyrightFileConfig createDefaultOptions() {
    return new CopyrightFileConfig();
  }

  @Override
  public TemplateCommentPanel createConfigurable(Project project, TemplateCommentPanel parentPane,
                                                 FileType fileType) {
    return new TemplateCommentPanel(fileType, parentPane, project) {
      @Override
      protected List<LocalizeValue> getLocationsInFile() {
        return List.of(
            LanguageCopyrightLocalize.radioLocationInFileBeforePackage(),
            LanguageCopyrightLocalize.radioLocationInFileBeforeImports(),
            LanguageCopyrightLocalize.radioLocationInFileBeforeClass()
        );
      }
    };
  }
}
