package lox;

import lox.loop_control_flow.Break;
import lox.loop_control_flow.Continue;
import lox.token.Token;
import lox.token.TokenType;
import lox.tool_gen.Stmt;
import lox.tool_gen.Expr;
import org.jetbrains.annotations.NotNull;

import java.util.*;

public class Interpreter implements Expr.Visitor<Object>, Stmt.Visitor<Void> {
    private final ModuleInfo moduleInfo;
    final Environment globals = new Environment();
    Interpreter currentInterpreter = this;
    Environment environment = globals;
    final Map<Expr, Integer> locals = new HashMap<>();
    final static StdLib stdLib = new StdLib();

    Interpreter(ModuleInfo moduleInfo) {
        this.moduleInfo = moduleInfo;

        stdLib.defineStdLib();
        globals.define("std", stdLib);
    }

    void interpret(List<Stmt> statements) {
        try {
            for (Stmt statement : statements) {
                execute(statement);
                currentInterpreter = this;
            }
        } catch (RuntimeError error) {
            moduleInfo.runtimeError(error);
        }
    }

    private Object evaluate(Expr expr) {
        return expr.accept(this);
    }

    private void execute(Stmt stmt) {
        stmt.accept(this);
    }

    void resolve(Expr expr, int depth) {
        locals.put(expr, depth);
    }

    void executeBlock(List<Stmt> statements, Environment environment) {
        Environment previous = this.environment;
        boolean didContinue = false;
        try {
            this.environment = environment;
            boolean isContinue = false;

            for (int i = 0; i < statements.size(); i++) {
                if (isContinue && statements.size() > i + 1) {
                    continue;
                }

                Stmt statement = statements.get(i);
                try {
                    execute(statement);
                } catch (Continue ignored) {
                    didContinue = isContinue = true;
                }
            }
        } finally {
            this.environment = previous;
        }

        if (didContinue) {
            throw new Continue();
        }
    }

    @Override
    public Void visitImportStmt(Stmt.Import stmt) {
        LoxModule module = new LoxModule(stmt.name);
        module.init();
        environment.define(Objects.requireNonNullElseGet(stmt.alias, () -> stmt.name).lexeme, module);
        return null;
    }

    @Override
    public Void visitBlockStmt(Stmt.Block stmt) {
        executeBlock(stmt.statements, new Environment(environment));
        return null;
    }

    @Override
    public Void visitClassStmt(Stmt.Class stmt) {
        Object superclass = null;
        if (stmt.superclass != null) {
            superclass = evaluate(stmt.superclass);
            if (!(superclass instanceof LoxClass)) {
                throw new RuntimeError(stmt.superclass.name, "Superclass must be a class.");
            }
        }

        environment.define(stmt.name.lexeme, null);

        if (stmt.superclass != null) {
            environment = new Environment(environment);
            environment.define("super", superclass);
        }

        Map<String, LoxFunction> methods = new HashMap<>();
        for (Stmt.Function method : stmt.methods) {
            assert method.name != null;
            LoxFunction function = new LoxFunction(method, environment, method.name.lexeme.equals("init"));
            methods.put(method.name.lexeme, function);
        }

        LoxClass klass = new LoxClass(stmt.name.lexeme, (LoxClass)superclass, methods);

        if (superclass != null) {
            environment = environment.enclosing;
        }

        environment.assign(stmt.name, klass);
        return null;
    }

    @Override
    public Void visitExpressionStmt(Stmt.Expression stmt) {
        evaluate(stmt.expression);
        return null;
    }

    @Override
    public Void visitFunctionStmt(@NotNull Stmt.Function stmt) {
        LoxFunction function = new LoxFunction(stmt, environment, false);
        assert stmt.name != null;
        environment.define(stmt.name.lexeme, function);
        return null;
    }

    @Override
    public Void visitIfStmt(Stmt.If stmt) {
        if (isTruthy(evaluate(stmt.condition))) {
            execute(stmt.thenBranch);
        } else if (stmt.elseBranch != null) {
            execute(stmt.elseBranch);
        }
        return null;
    }

    @Override
    public Void visitPrintStmt(Stmt.Print stmt) {
        Object value = evaluate(stmt.expression);
        System.out.println(stringify(value));
        return null;
    }

    @Override
    public Void visitReturnStmt(Stmt.Return stmt) {
        Object value = null;
        if (stmt.value != null) value = evaluate(stmt.value);

        throw new Return(value);
    }

    @Override
    public Void visitVarStmt(Stmt.Var stmt) {
        Object value = null;
        if (stmt.initializer != null) {
            value = evaluate(stmt.initializer);
        }

        environment.define(stmt.name.lexeme, value);
        return null;
    }

    @Override
    public Void visitWhileStmt(Stmt.While stmt) {
        try {
            while (isTruthy(evaluate(stmt.condition))) {
                try {
                    execute(stmt.body);
                } catch (Continue ignored) {}
            }

        } catch (Break b) {
            return null;
        }

        return null;
    }

    @Override
    public Void visitBreakStmt(@NotNull Stmt.Break stmt) {
        throw new Break();
    }

    public Void visitContinueStmt(@NotNull Stmt.Continue stmt) {
        throw new Continue();
    }

    @Override
    public Object visitAssignExpr(Expr.Assign expr) {
        Object value = evaluate(expr.value);

        Integer distance = locals.get(expr);
        if (distance != null) {
            environment.assignAt(distance, expr.name, value);
        } else {
            globals.assign(expr.name, value);
        }

        return value;
    }

    @Override
    public Object visitBinaryExpr(Expr.Binary expr) {
        Object left = evaluate(expr.left);
        Object right = evaluate(expr.right);

        switch (expr.operator.type) {
            case BANG_EQUAL: return !isEqual(left, right);
            case EQUAL_EQUAL: return isEqual(left, right);
            case GREATER:
                checkNumberOperands(expr.operator, left, right);
                return (double)left > (double)right;
            case GREATER_EQUAL:
                checkNumberOperands(expr.operator, left, right);
                return (double)left >= (double)right;
            case LESS:
                checkNumberOperands(expr.operator, left, right);
                return (double)left < (double)right;
            case LESS_EQUAL:
                checkNumberOperands(expr.operator, left, right);
                return (double)left <= (double)right;
            case MINUS:
                checkNumberOperands(expr.operator, left, right);
                return (double)left - (double)right;
            case PLUS:
                if (left instanceof Double leftDouble && right instanceof Double rightDouble) {
                    return leftDouble + rightDouble;
                }

                if (left instanceof String leftString && right instanceof String rightString) {
                    return leftString + rightString;
                }

                if (left instanceof String leftString && right instanceof Double rightDouble) {
                    return leftString + rightDouble;
                }

                if (left instanceof Double leftDouble && right instanceof String rightString) {
                    return leftDouble + rightString;
                }

                throw new RuntimeError(expr.operator, "Operands must be numbers or strings.");
            case SLASH:
                checkNumberOperands(expr.operator, left, right);
                return (double)left / (double)right;
            case STAR:
                checkNumberOperands(expr.operator, left, right);
                return (double)left * (double)right;
            case PERCENT:
                checkNumberOperands(expr.operator, left, right);
                return (double)left % (double)right;
        }

        // Unreachable.
        return null;
    }

    @Override
    public Object visitCallExpr(Expr.Call expr) {
        Object callee = evaluate(expr.callee);

        List<Object> arguments = new ArrayList<>();
        for (Expr argument : expr.arguments) {
            arguments.add(evaluate(argument));
        }

        if (!(callee instanceof LoxCallable callable)) {
            throw new RuntimeError(expr.paren, "Can only call functions and classes.");
        }

        if (arguments.size() != callable.arity()) {
            throw new RuntimeError(expr.paren, "Expected " +
                    callable.arity() + " arguments but got " +
                    arguments.size() + ".");
        }

        return callable.call(currentInterpreter, arguments);
    }

    @Override
    public Object visitLambdaExpr(Expr.Lambda expr) {
        return new LoxFunction(expr.function, environment, false);
    }

    @Override
    public Object visitGetExpr(Expr.Get expr) {
        Object object = evaluate(expr.obj);

        if (object instanceof LoxInstance instance) {
            return instance.get(expr.name);
        } else if (object instanceof LoxModule module) {
            currentInterpreter = module.interpreter;
            return module.get(expr.name);
        } else if (object instanceof StdLib std) {
            return std.get(expr.name);
        }

        throw new RuntimeError(expr.name, "Only instances and modules have properties.");
    }

    @Override
    public Object visitGroupingExpr(Expr.Grouping expr) {
        return evaluate(expr.expression);
    }

    @Override
    public Object visitLiteralExpr(Expr.Literal expr) {
        return expr.value;
    }

    @Override
    public Object visitIndexAccessExpr(Expr.IndexAccess expr) {
        Object obj = evaluate(expr.obj);
        Object index = evaluate(expr.index);

        if (obj instanceof ArrayList arrayList) {
            return evaluate((Expr)arrayList.get((int)(double)index));
        } else {
            // TODO:
        }
        return null;
    }

    @Override
    public Object visitLogicalExpr(Expr.Logical expr) {
        Object left = evaluate(expr.left);

        if (expr.operator.type == TokenType.OR) {
            if (isTruthy(left)) return left;
        } else {
            if (!isTruthy(left)) return left;
        }

        return evaluate(expr.right);
    }

    @Override
    public Object visitSetExpr(Expr.Set expr) {
        Object object = evaluate(expr.obj);

        if (object instanceof LoxInstance instance) {
            Object value = evaluate(expr.value);
            instance.set(expr.name, value);
            return value;
        } else if (object instanceof LoxModule module) {
            Object value = evaluate(expr.value);
            module.set(expr.name, value);
            return value;
        } else if (object instanceof StdLib std) {
            std.set(expr.name, evaluate(expr.value));
        }

        throw new RuntimeError(expr.name, "Only instances and modules have fields.");
    }

    @Override
    public Object visitSuperExpr(@NotNull Expr.Super expr) {
        int distance = locals.get(expr);
        LoxClass superclass = (LoxClass)environment.getAt( distance, "super");
        LoxInstance object = (LoxInstance)environment.getAt(distance - 1, "this");
        LoxFunction method = superclass.findMethod(expr.method.lexeme);

        if (method == null) {
            throw new RuntimeError(expr.method, "Undefined property '" + expr.method.lexeme + "'.");
        }

        return method.bind(object);
    }

    @Override
    public Object visitThisExpr(@NotNull Expr.This expr) {
        return lookUpVariable(expr.keyword, expr);
    }

    @Override
    public Object visitUnaryExpr(Expr.Unary expr) {
        Object right = evaluate(expr.right);

        return switch (expr.operator.type) {
            case BANG -> !isTruthy(right);
            case MINUS -> {
                checkNumberOperand(expr.operator, right);
                yield -(double) right;
            }
            default -> null; // Unreachable.
        };
    }

    @Override
    public Object visitVariableExpr(@NotNull Expr.Variable expr) {
        return lookUpVariable(expr.name, expr);
    }

    private Object lookUpVariable(Token name, Expr expr) {
        Integer distance = locals.get(expr);
        if (distance != null) {
            return environment.getAt(distance, name.lexeme);
        } else {
            return globals.get(name);
        }
    }

    private void checkNumberOperand(Token operator, Object operand) {
        if (operand instanceof Double) return;
        throw new RuntimeError(operator, "Operand must be a number.");
    }

    private void checkNumberOperands(Token operator, Object left, Object right) {
        if (left instanceof Double && right instanceof Double) return;
        throw new RuntimeError(operator, "Operands must be numbers.");
    }

    private boolean isTruthy(Object object) {
        if (object == null) return false;
        if (object instanceof Boolean) return (boolean)object;
        return true;
    }

    private boolean isEqual(Object a, Object b) {
        if (a == null && b == null) return true;
        if (a == null) return false;

        return a.equals(b);
    }

    private String stringify(Object object) {
        if (object == null) return "nil";

        if (object instanceof Double) {
            String text = object.toString();
            if (text.endsWith(".0")) {
                text = text.substring(0, text.length() - 2);
            }
            return text;
        }

        return object.toString();
    }
}
