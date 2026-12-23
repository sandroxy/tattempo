#import <React/RCTBridgeModule.h>
#import <React/RCTInvalidating.h>
#import <TattempoSpec/TattempoSpec.h>
#import "TattempoReactNative-Swift.h"

@interface RNTattempoModule : NSObject <NativeTattempoSpec, RCTInvalidating>
@end

@implementation RNTattempoModule {
    TattempoBinding *_binding;
}

RCT_EXPORT_MODULE(Tattempo)
+ (BOOL)requiresMainQueueSetup { return NO; }

- (instancetype)init {
    if ((self = [super init])) {
        _binding = [TattempoBinding new];
    }
    return self;
}

- (void)request:(NSString *)input resolve:(RCTPromiseResolveBlock)resolve reject:(RCTPromiseRejectBlock)reject {
    [_binding request:input completion:^(NSString *result) { resolve(result); }];
}

- (void)invalidate { [_binding invalidate]; }

- (std::shared_ptr<facebook::react::TurboModule>)getTurboModule:
    (const facebook::react::ObjCTurboModule::InitParams &)params {
    return std::make_shared<facebook::react::NativeTattempoSpecJSI>(params);
}
@end
