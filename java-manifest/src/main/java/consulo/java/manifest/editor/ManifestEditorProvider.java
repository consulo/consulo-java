package consulo.java.manifest.editor;

import org.jspecify.annotations.Nullable;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.fileEditor.FileEditorRequest;
import consulo.disposer.Disposer;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorPolicy;
import consulo.fileEditor.FileEditorProvider;
import consulo.fileEditor.FileEditorState;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import org.jdom.Element;
import org.osmorc.manifest.lang.ManifestFileType;

/**
 * @author VISTALL
 * @since 12:29/03.05.13
 */
//@ExtensionImpl disabled due editor tabs problem
public abstract class ManifestEditorProvider implements FileEditorProvider<FileEditorRequest<VirtualFile>> {
  public static final String EDITOR_ID = ManifestEditorProvider.class.getName();

  @Override
  public Coroutine<FileEditorRequest<VirtualFile>, @Nullable FileEditorRequest<VirtualFile>> acceptAsync() {
    return FileEditorProvider.acceptIf(request -> request.file().getFileType() instanceof ManifestFileType ? request : null);
  }

  @Override
  @RequiredUIAccess
  public FileEditor create(FileEditorRequest<VirtualFile> request) {
    return new ManifestEditor(request.project(), request.file());
  }

  @Override
  public void disposeEditor(FileEditor editor) {
    Disposer.dispose(editor);
  }

  @Override
  public FileEditorState readState(Element sourceElement, Project project, VirtualFile file) {
    return FileEditorState.INSTANCE;
  }

  @Override
  public void writeState(FileEditorState state, Project project, Element targetElement) {
  }

  @Override
  public String getEditorTypeId() {
    return EDITOR_ID;
  }

  @Override
  public FileEditorPolicy getPolicy() {
    return FileEditorPolicy.PLACE_BEFORE_DEFAULT_EDITOR;
  }
}
