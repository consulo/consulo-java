package com.intellij.java.impl.usageView;

import consulo.annotation.component.ExtensionImpl;
import consulo.localize.LocalizeValue;
import consulo.usage.UsageContextPanel;
import consulo.usage.UsageView;


@ExtensionImpl
public class UsageContextDataflowFromPanelProvider extends UsageContextDataflowToPaneProvider {
  @Override
  public UsageContextPanel create(UsageView usageView) {
    return new UsageContextDataflowFromPanel(usageView.getProject(), usageView.getPresentation());
  }

  @Override
  public LocalizeValue getTabTitle() {
    return LocalizeValue.localizeTODO("Dataflow from Here");
  }
}
