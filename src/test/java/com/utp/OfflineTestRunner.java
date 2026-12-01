package com.utp;

import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;

/** Small fallback runner for an offline Maven sandbox without the Surefire JUnit provider. */
public final class OfflineTestRunner {
    private OfflineTestRunner() { }

    public static void main(String[] args) throws Exception {
        List<String> classes = List.of(
                "com.utp.service.CouponDiscountPolicyTest",
                "com.utp.model.dto.ProductCatalogDTOTest",
                "com.utp.i18n.ResourceBundleParityTest",
                "com.utp.web.filter.AuthFilterRecoveryTest",
                "com.utp.i18n.CatalogAdminBeanTest");
        int passed = 0;
        for (String className : classes) {
            Class<?> testClass = Class.forName(className);
            var constructor = testClass.getDeclaredConstructor();
            constructor.setAccessible(true);
            Object instance = constructor.newInstance();
            for (Method method : testClass.getDeclaredMethods()) {
                if (!method.isAnnotationPresent(Test.class)) continue;
                method.setAccessible(true);
                try {
                    method.invoke(instance);
                    System.out.println("PASS " + className + "#" + method.getName());
                    passed++;
                } catch (InvocationTargetException e) {
                    Throwable cause = e.getCause();
                    System.err.println("FAIL " + className + "#" + method.getName() + ": " + cause);
                    throw new AssertionError(cause);
                }
            }
        }
        if (passed != 10) throw new AssertionError("Expected 10 checks; executed " + passed);
        System.out.println("Passed " + passed + " offline smoke checks.");
    }
}
