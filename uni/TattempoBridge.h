#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN
@interface TattempoBinding : NSObject
@property(class, nonatomic, readonly) TattempoBinding *shared;
- (void)request:(NSString *)input completion:(void (^)(NSString *json))completion;
- (void)invalidate;
@end
NS_ASSUME_NONNULL_END
