package com.utp.controller.facade;

import com.utp.controller.facade.interfaces.IAuthFacade;
import com.utp.model.dto.UserSesionDTO;
import com.utp.model.entity.EmployeeEntity;
import com.utp.model.entity.UserEntity;
import com.utp.persistence.dao.UserDAO;
import com.utp.util.PasswordUtil;

import java.sql.SQLException;

/** Fachada de autenticación y registro (RN01: correo único). */
public class AuthFacade implements IAuthFacade {

    private final UserDAO userDAO = new UserDAO();

    /**
     * Registra un cliente. En {@code user.passwordHash} llega la contraseña en
     * claro desde el formulario; aquí se reemplaza por su hash PBKDF2.
     */
    @Override
    public boolean registerClient(UserEntity user) {
        try {
            if (userDAO.findByEmail(user.getEmail()) != null) {
                return false; // RN01: no se registra un correo que ya existe
            }
            if (userDAO.existsByDni(user.getDni())) {
                return false; // un DNI = una cuenta
            }
            user.setPasswordHash(PasswordUtil.hash(user.getPasswordHash()));
            return userDAO.registerClient(user);
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public UserSesionDTO login(String email, String password) {
        try {
            return userDAO.login(email, password);
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public boolean registerEmployee(UserEntity user, EmployeeEntity employee, int idAdminCreator) {
        try {
            user.setPasswordHash(PasswordUtil.hash(user.getPasswordHash()));
            return userDAO.registerEmployee(user, employee, idAdminCreator);
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }
}
