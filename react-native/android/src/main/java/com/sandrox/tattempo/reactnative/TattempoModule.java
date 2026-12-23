package com.sandrox.tattempo.reactnative;
import com.facebook.react.bridge.Promise;
import com.facebook.react.bridge.ReactApplicationContext;
import com.facebook.react.module.annotations.ReactModule;
import com.sandrox.tattempo.bridge.TattempoBinding;

@ReactModule(name = TattempoModule.NAME)
public final class TattempoModule extends NativeTattempoSpec {
    static final String NAME = "Tattempo";
    private final TattempoBinding binding = new TattempoBinding();

    TattempoModule(ReactApplicationContext context) {
        super(context);
    }
    @Override
    public String getName() {
        return NAME;
    }
    @Override
    public void request(String input, Promise promise) {
        binding.request(getReactApplicationContext().getCurrentActivity(), input, promise::resolve);
    }
    @Override
    public void invalidate() {
        binding.invalidate();
        super.invalidate();
    }
}
