#import "DCUniModule.h"
#import <TattempoBridge/TattempoBridge.h>

@interface TattempoModule : DCUniModule
@end

@implementation TattempoModule {
    TattempoBinding *_binding;
}
UNI_EXPORT_METHOD(@selector(request:callback:))
- (void)request:(NSString *)input callback:(UniModuleKeepAliveCallback)callback {
    if (!_binding) _binding = [TattempoBinding new];
    [_binding request:input completion:^(NSString *result) { callback(result, NO); }];
}
- (void)dealloc { [_binding invalidate]; }
@end
