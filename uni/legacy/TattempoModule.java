package com.sandrox.tattempo.uni;

import android.app.Activity;
import android.content.Context;
import com.sandrox.tattempo.bridge.TattempoBinding;
import io.dcloud.feature.uniapp.annotation.UniJSMethod;
import io.dcloud.feature.uniapp.bridge.UniJSCallback;
import io.dcloud.feature.uniapp.common.UniModule;

public final class TattempoModule extends UniModule {
    private final TattempoBinding binding = new TattempoBinding();

    @UniJSMethod(uiThread = true)
    public void request(String input, UniJSCallback done) {
        Context context = mUniSDKInstance == null ? null : mUniSDKInstance.getContext();
        binding.request(context instanceof Activity ? (Activity) context : null, input, done::invoke);
    }

    @Override
    public void onActivityDestroy() {
        binding.invalidate();
        super.onActivityDestroy();
    }
}
