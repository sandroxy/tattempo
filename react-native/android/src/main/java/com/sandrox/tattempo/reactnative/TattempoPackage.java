package com.sandrox.tattempo.reactnative;
import com.facebook.react.BaseReactPackage;
import com.facebook.react.bridge.NativeModule;
import com.facebook.react.bridge.ReactApplicationContext;
import com.facebook.react.module.model.ReactModuleInfo;
import com.facebook.react.module.model.ReactModuleInfoProvider;
import java.util.Collections;

public final class TattempoPackage extends BaseReactPackage {
    @Override
    public NativeModule getModule(String name, ReactApplicationContext context) {
        return TattempoModule.NAME.equals(name) ? new TattempoModule(context) : null;
    }
    @Override
    public ReactModuleInfoProvider getReactModuleInfoProvider() {
        return ()
                   -> Collections.singletonMap(TattempoModule.NAME,
                       new ReactModuleInfo(
                           TattempoModule.NAME, TattempoModule.class.getName(), false, false, false, true));
    }
}
