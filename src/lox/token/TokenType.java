package lox.token;

public enum TokenType {
    // Single-character tokens.
    LEFT_PAREN, RIGHT_PAREN, LEFT_BRACE, RIGHT_BRACE,
    LEFT_BRACKET, RIGHT_BRACKET, COMMA, DOT, MINUS, PLUS,
    SEMICOLON, SLASH, STAR, PERCENT,

    // One or two character tokens.
    BANG, BANG_EQUAL,
    EQUAL, EQUAL_EQUAL,
    GREATER, GREATER_EQUAL,
    LESS, LESS_EQUAL,

    // Literals.
    IDENTIFIER, STRING, NUMBER,

    // Keywords.
    FUN, DEF, LAMBDA, RETURN, CLASS, SUPER, THIS,
    WHILE, FOR, BREAK, CONTINUE,
    TRUE, FALSE, NIL,
    VAR, CONST,
    IMPORT, AS,
    IF, ELSE,
    AND, OR,
    PRINT,

    EOF
}
