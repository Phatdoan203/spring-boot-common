package com.phat.common.aop.expression;

import org.springframework.expression.EvaluationException;
import org.springframework.expression.ParseException;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.SimpleEvaluationContext;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.regex.Pattern;

public class SpelExpressionResolver {
    private static final Pattern PATH = Pattern.compile("#[a-zA-Z_][a-zA-Z_0-9]*(?:[.][a-zA-Z_][a-zA-Z_0-9]*){0,8}");
    private static final Pattern SENSITIVE = Pattern.compile(
            "password|passwd|secret|token|credential|authorization|cookie|api_?key|class", Pattern.CASE_INSENSITIVE);
    private final SpelExpressionParser parser = new SpelExpressionParser();

    public String resolve(String path, Method method, Object[] args) {
        if (path == null || path.length() > 256 || !PATH.matcher(path).matches()
                || SENSITIVE.matcher(path).find()) {
            return null;
        }
        var context = SimpleEvaluationContext.forReadOnlyDataBinding().build();
        var parameters = method.getParameters();
        for (int i = 0; i < parameters.length; i++) {
            if (parameters[i].isNamePresent()) context.setVariable(parameters[i].getName(), args[i]);
        }
        for (int i = 0; i < args.length; i++) {
            context.setVariable("p" + i, args[i]);
            context.setVariable("a" + i, args[i]);
        }
        try {
            Object value = parser.parseExpression(path).getValue(context);
            return switch (value) {
                case String id -> id;
                case Long id -> id.toString();
                case Integer id -> id.toString();
                case UUID id -> id.toString();
                case null, default -> null;
            };
        } catch (EvaluationException | ParseException invalidPath) {
            return null;
        }
    }
}
