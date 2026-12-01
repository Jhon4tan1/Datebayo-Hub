package com.utp.config;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * Fábrica de conexiones JDBC a PostgreSQL.
 *
 * Cambio respecto al APF2: ya no comparte una única conexión global (no es
 * seguro con varios usuarios a la vez en JSF) ni lleva credenciales escritas
 * en el código. Cada llamada a {@link #getConexion()} devuelve una conexión
 * nueva que el DAO cierra con try-with-resources.
 */
public class ConnectionPostgresSQL {

    private static final ConnectionPostgresSQL INSTANCIA = new ConnectionPostgresSQL();

    private ConnectionPostgresSQL() {
        try {
            Class.forName("org.postgresql.Driver");
        } catch (ClassNotFoundException e) {
            System.err.println("Driver de PostgreSQL no encontrado: " + e.getMessage());
        }
    }

    public static ConnectionPostgresSQL getInstancia() {
        return INSTANCIA;
    }

    public Connection getConexion() {
        String url = AppConfig.get("datebayo.db.url", "jdbc:postgresql://localhost:5432/datebayo_hub");
        String user = AppConfig.get("datebayo.db.user", "postgres");
        String pass = AppConfig.get("datebayo.db.password", "");
        try {
            return DriverManager.getConnection(url, user, pass);
        } catch (SQLException e) {
            // Los DAO capturan SQLException; aquí se propaga como no verificada
            // para que el mensaje llegue claro al log del servidor.
            throw new IllegalStateException("No se pudo conectar a la base de datos (" + url + "): "
                    + e.getMessage(), e);
        }
    }
}
