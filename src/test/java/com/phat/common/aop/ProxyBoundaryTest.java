package com.phat.common.aop;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.aop.framework.ProxyFactory;
import static org.junit.jupiter.api.Assertions.*;

class ProxyBoundaryTest {
    public interface Calls {
        void outer();
        void inner();
    }

    public static class Target implements Calls {
        int count;
        public void outer() { inner(); }
        public void inner() { count++; }
    }

    @Test
    void selfInvocationBypassesBothProxyTypes() {
        for (boolean classProxy : new boolean[]{false, true}) {
            Target target = new Target();
            var factory = new ProxyFactory(target);
            factory.setProxyTargetClass(classProxy);
            var intercepted = new ArrayList<String>();
            factory.addAdvice((MethodInterceptor) invocation -> {
                intercepted.add(invocation.getMethod().getName());
                return invocation.proceed();
            });
            Calls proxy = (Calls) factory.getProxy();
            proxy.outer();
            proxy.inner();
            assertEquals(2, target.count);
            assertEquals(List.of("outer", "inner"), intercepted);
        }
    }
}
