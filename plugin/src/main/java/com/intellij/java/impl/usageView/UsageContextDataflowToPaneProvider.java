package com.intellij.java.impl.usageView;

import com.intellij.java.language.psi.PsiJavaFile;
import com.intellij.java.language.psi.PsiVariable;
import consulo.annotation.component.ExtensionImpl;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.usage.*;


@ExtensionImpl
public class UsageContextDataflowToPaneProvider implements UsageContextPanelProvider {
  @Override
  public UsageContextPanel create(UsageView usageView) {
    return new UsageContextDataflowToPanel(usageView.getProject(), usageView.getPresentation());
  }

  @Override
  public boolean isAvailableFor(UsageView usageView) {
    UsageTarget[] targets = usageView.getTargets();
    if (targets.length == 0) {
      return false;
    }
    UsageTarget target = targets[0];
    if (!(target instanceof PsiElementUsageTarget)) {
      return false;
    }
    PsiElement element = ((PsiElementUsageTarget) target).getElement();
    if (element == null || !element.isValid()) {
      return false;
    }
    if (!(element instanceof PsiVariable)) {
      return false;
    }
    PsiFile file = element.getContainingFile();
    return file instanceof PsiJavaFile;
  }

  @Override
  public LocalizeValue getTabTitle() {
    return LocalizeValue.localizeTODO("Dataflow to Here");
  }
}
