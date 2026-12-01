package com.utp.persistence.dao;

import com.utp.config.ConnectionPostgresSQL;
import com.utp.model.dto.CampaniaDTO;
import com.utp.model.dto.CuponDTO;
import com.utp.model.dto.ProductCatalogDTO;
import com.utp.model.entity.CategoryEntity;
import com.utp.model.entity.ProductEntity;
import com.utp.model.entity.ProductTypeEntity;
import com.utp.util.enums.ProductStatus;
import com.utp.util.mappers.CatalogMapper;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

public class CatalogDAO {
    private static final Logger LOGGER = Logger.getLogger(CatalogDAO.class.getName());
    /** Stock adquirible de demo, separado de unidades comerciales no verificadas. */
    public static final String SELLABLE_STOCK_SQL =
            "CASE WHEN p.es_demo OR p.venta_verificada THEN COALESCE(i.cantidad_disponible,0) " +
            "WHEN tp.codigo='CUENTA_PERFIL' THEN LEAST(COALESCE(i.cantidad_disponible,0), GREATEST(0, " +
            "(SELECT COUNT(*) FROM perfil_digital d JOIN cuenta_digital a ON a.id_cuenta=d.id_cuenta " +
            " WHERE a.id_producto=p.id_producto AND a.estado='disponible' AND d.estado='disponible' " +
            " AND a.observaciones LIKE 'DEMO_DATA:%') - " +
            "COALESCE((SELECT SUM(GREATEST(dv.cantidad-COALESCE((SELECT COUNT(*) FROM asignacion_producto ap " +
            " WHERE ap.id_detalle=dv.id_detalle AND ap.id_perfil IS NOT NULL AND ap.estado IN ('asignada','entregada')),0),0)) " +
            " FROM detalle_venta dv JOIN venta v ON v.id_venta=dv.id_venta " +
            " WHERE dv.id_producto=p.id_producto AND v.estado IN ('pago_en_revision','pago_confirmado','en_proceso','parcialmente_entregada')),0))) " +
            "WHEN tp.codigo IN ('SUSCRIPCION','CUENTA_COMPLETA','LICENCIA_DIGITAL','TARJETA_DIGITAL') " +
            "THEN LEAST(COALESCE(i.cantidad_disponible,0),(SELECT COUNT(*) FROM inventario_unidad_digital u WHERE u.id_producto=p.id_producto " +
            " AND u.estado='disponible' AND u.es_demo=TRUE)) ELSE 0 END";
    private static final String HAS_DEMO_INVENTORY_SQL =
            "EXISTS (SELECT 1 FROM tipo_producto t WHERE t.id_tipo_producto=p.id_tipo_producto AND (" +
            "(t.codigo='CUENTA_PERFIL' AND EXISTS (SELECT 1 FROM cuenta_digital a JOIN perfil_digital d ON d.id_cuenta=a.id_cuenta " +
            " WHERE a.id_producto=p.id_producto AND a.estado='disponible' AND d.estado='disponible' " +
            " AND a.observaciones LIKE 'DEMO_DATA:%')) OR " +
            "(t.codigo IN ('SUSCRIPCION','CUENTA_COMPLETA','LICENCIA_DIGITAL','TARJETA_DIGITAL') " +
            " AND EXISTS (SELECT 1 FROM inventario_unidad_digital u WHERE u.id_producto=p.id_producto " +
            " AND u.estado='disponible' AND u.es_demo=TRUE))))";

    /**
     * PATRON DAO: consulta productos, categorias y stock en PostgreSQL.
     * REGLA RN04: se muestran solamente productos con estado "publicado".
     * CatalogMapper convierte cada ResultSet a un ProductCatalogDTO.
     */
    public List<ProductCatalogDTO> showProductsInTheCatalog() throws SQLException {
        List<ProductCatalogDTO> list = new ArrayList<>();

        String sql = "SELECT p.id_producto, p.nombre AS nombre_producto, p.descripcion, c.nombre AS nombre_categoria, " +
                "tp.codigo AS codigo_tipo_producto, p.division, p.precio, p.imagen_url, " +
                "COALESCE(i.cantidad_disponible,0) AS cantidad_disponible, " + SELLABLE_STOCK_SQL + " AS cantidad_disponible_venta, " +
                "tp.requiere_datos_cliente, p.es_demo, p.venta_verificada, " +
                "p.precio_referencial, p.destacado, p.duracion, p.requisitos_compra " +
                "FROM producto p " +
                "INNER JOIN categoria c ON p.id_categoria = c.id_categoria " +
                "INNER JOIN tipo_producto tp ON p.id_tipo_producto = tp.id_tipo_producto " +
                "LEFT JOIN inventario i ON p.id_producto = i.id_producto " +
                // RN04 - CATALOGO PUBLICO: SQL excluye productos pausados.
                // PARA DECIR: "Solo muestro productos publicados".
                "WHERE p.estado = 'publicado' " +
                "AND NOT EXISTS (SELECT 1 FROM producto_alias_catalogo_v3 pa WHERE pa.id_producto_alias=p.id_producto) " +
                "ORDER BY p.destacado DESC, p.nombre";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                list.add(CatalogMapper.toProductCatalogDTO(rs));
            }
        }
        return list;
    }

    public Optional<ProductCatalogDTO> getProductDetail(int idProduct) throws SQLException {
        ProductCatalogDTO product = null;

        String sql = "SELECT p.id_producto, p.nombre AS nombre_producto, p.descripcion, c.nombre AS nombre_categoria, " +
                "tp.codigo AS codigo_tipo_producto, p.division, p.precio, p.imagen_url, " +
                "COALESCE(i.cantidad_disponible,0) AS cantidad_disponible, " + SELLABLE_STOCK_SQL + " AS cantidad_disponible_venta, " +
                "tp.requiere_datos_cliente, p.es_demo, p.venta_verificada, " +
                "p.precio_referencial, p.destacado, p.duracion, p.requisitos_compra " +
                "FROM producto p " +
                "INNER JOIN categoria c ON p.id_categoria = c.id_categoria " +
                "INNER JOIN tipo_producto tp ON p.id_tipo_producto = tp.id_tipo_producto " +
                "LEFT JOIN inventario i ON p.id_producto = i.id_producto " +
                "WHERE p.id_producto = ? AND p.estado = 'publicado' " +
                "AND NOT EXISTS (SELECT 1 FROM producto_alias_catalogo_v3 pa WHERE pa.id_producto_alias=p.id_producto)";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, idProduct);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    // Reutilizamos el mapper que ya tienes definido para el catálogo
                    product = CatalogMapper.toProductCatalogDTO(rs);
                }
            }
        }
        return Optional.ofNullable(product);
    }
    public boolean createProduct(ProductEntity p) {
        if (p == null || p.getProductStatus() == null || !isManuallySelectableStatus(p.getProductStatus())
                || p.getMinimumQuantity() < 1
                || (p.getMacximumQuantity() != null && p.getMacximumQuantity() < p.getMinimumQuantity())
                || p.getStockAvailable() < 0 || p.getStockAvailable() > 1_000_000
                || !Double.isFinite(p.getPrice()) || p.getPrice() < 0
                || (p.getProductStatus() == ProductStatus.publicado
                && (p.getPrice() <= 0 || (!p.isDemoOnly() && !p.isSaleVerified())))) {
            return false;
        }

        String insertProduct = "INSERT INTO producto (id_categoria, id_tipo_producto, nombre, descripcion, notas_admin, imagen_url, precio, estado, creado_por, " +
                "division, duracion, requisitos_compra, es_demo, venta_verificada, precio_referencial, destacado, " +
                "permite_compra_multiple, cantidad_minima, cantidad_maxima) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id_producto";
        String insertInventory = "INSERT INTO inventario(id_producto,cantidad_disponible,cantidad_reservada,stock_minimo,es_demo) " +
                "VALUES(?,?,0,0,?)";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion()) {
            conn.setAutoCommit(false);
            try {
                int productId;
                try (PreparedStatement ps = conn.prepareStatement(insertProduct)) {
                    ps.setInt(1, p.getIdCategory());
                    ps.setInt(2, p.getIdProductType());
                    ps.setString(3, p.getName());
                    ps.setString(4, p.getDescription());
                    ps.setString(5, p.getAdminNotes());
                    ps.setString(6, p.getUrlImage());
                    ps.setDouble(7, p.getPrice());
                    ps.setString(8, p.getProductStatus().name());
                    ps.setInt(9, p.getCreatedBy());
                    ps.setString(10, p.getDivision());
                    ps.setString(11, p.getDuration());
                    ps.setString(12, p.getPurchaseRequirements());
                    ps.setBoolean(13, p.isDemoOnly());
                    ps.setBoolean(14, p.isSaleVerified());
                    ps.setBoolean(15, p.isReferencePrice());
                    ps.setBoolean(16, p.isFeatured());
                    ps.setBoolean(17, p.isAllowsMiltiplePurchases());
                    ps.setInt(18, p.getMinimumQuantity());
                    if (p.getMacximumQuantity() == null) ps.setNull(19, java.sql.Types.INTEGER);
                    else ps.setInt(19, p.getMacximumQuantity());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            conn.rollback();
                            return false;
                        }
                        productId = rs.getInt("id_producto");
                    }
                }
                try (PreparedStatement ps = conn.prepareStatement(insertInventory)) {
                    ps.setInt(1, productId);
                    ps.setInt(2, p.getStockAvailable());
                    ps.setBoolean(3, p.isDemoOnly());
                    ps.executeUpdate();
                }
                conn.commit();
                return true;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    private static boolean isManuallySelectableStatus(ProductStatus status) {
        return status == ProductStatus.borrador || status == ProductStatus.publicado
                || status == ProductStatus.pausado;
    }

    /**
     * REGLA RN11: CREACION DE CAMPANAS PROMOCIONALES.
     * El administrador define nombre y porcentaje (ej.: "Navidad 20%").
     * La BD registra el inicio en el momento actual y el fin 30 dias despues.
     * IMPORTANTE: el codigo no comprueba si hoy es un feriado o fecha especial;
     * el administrador decide el nombre/ocasion de cada campana.
     */
    public boolean insertCampaing(String name, double percentage, int idAdmin) {
        // =======================================================
        // RN11 - CAMPANAS DE DESCUENTO (IMPLEMENTADA)
        // Guarda nombre, porcentaje, inicio ahora y fin en 30 dias.
        // Ejemplo: "Navidad - 20%" (ingresado por el administrador).
        // NO detecta automaticamente dias festivos.
        // PARA DECIR: "Creamos promociones asociadas a campañas".
        // =======================================================
        String sql = "INSERT INTO campania_descuento (nombre, porcentaje_descuento, fecha_inicio, fecha_fin, estado, creado_por) " +
                "VALUES (?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP + INTERVAL '30 days', 'activa', ?)";
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, name);
            ps.setDouble(2, percentage);
            ps.setInt(3, idAdmin);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) { e.printStackTrace(); return false; }
    }

    public boolean saveCampaign(String name, String type, double amount,
                                java.time.LocalDate start, java.time.LocalDate end,
                                String status, int adminId, Integer campaignId) {
        if (name == null || name.isBlank() || name.trim().length() > 100 || start == null || end == null
                || !end.isAfter(start) || !("porcentaje".equals(type) || "monto_fijo".equals(type))
                || !Double.isFinite(amount) || amount <= 0
                || ("porcentaje".equals(type) && amount > 100)
                || !("activa".equals(status) || "inactiva".equals(status))) return false;
        String sql = campaignId == null
                ? "INSERT INTO campania_descuento(nombre,porcentaje_descuento,fecha_inicio,fecha_fin,estado,creado_por,tipo_descuento,monto_descuento,actualizado_por) VALUES(?,?,?,?,?,?,?,?,?)"
                : "UPDATE campania_descuento SET nombre=?,porcentaje_descuento=?,fecha_inicio=?,fecha_fin=?,estado=?,tipo_descuento=?,monto_descuento=?,actualizado_por=?,actualizado_en=CURRENT_TIMESTAMP WHERE id_campania=?";
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps = conn.prepareStatement(sql)) {
            int i = 1;
            ps.setString(i++, name.trim());
            ps.setDouble(i++, "porcentaje".equals(type) ? amount : 0d);
            ps.setTimestamp(i++, java.sql.Timestamp.valueOf(start.atStartOfDay()));
            ps.setTimestamp(i++, java.sql.Timestamp.valueOf(end.atTime(java.time.LocalTime.MAX)));
            ps.setString(i++, status);
            if (campaignId == null) ps.setInt(i++, adminId);
            if (campaignId == null) {
                ps.setString(i++, type); ps.setBigDecimal(i++, "monto_fijo".equals(type) ? java.math.BigDecimal.valueOf(amount) : null);
                ps.setInt(i, adminId);
            } else {
                ps.setString(i++, type); ps.setBigDecimal(i++, "monto_fijo".equals(type) ? java.math.BigDecimal.valueOf(amount) : null);
                ps.setInt(i++, adminId); ps.setInt(i, campaignId);
            }
            return ps.executeUpdate() == 1;
        } catch (SQLException e) { e.printStackTrace(); return false; }
    }

    /**
     * CUPON ASIGNADO: crea codigo aleatorio y relaciona cupon/cliente.
     * Emplea una transaccion para registrar ambos cambios conjuntamente.
     */
    public boolean assignCouponToCustomer(int idCampania, int idClient, int idEmployeeGenerator) {
        boolean exito = false;
        String couponCode = "DESC-" + java.util.UUID.randomUUID().toString().substring(0, 4).toUpperCase();

        String sqlCupon = "INSERT INTO cupon (id_campania, codigo, creado_por) VALUES (?, ?, ?) RETURNING id_cupon";
        String sqlAsignar = "INSERT INTO cupon_asignado (id_cupon, id_cliente, asignado_por) VALUES (?, ?, ?)";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion()) {
            conn.setAutoCommit(false);
            try (PreparedStatement psCupon = conn.prepareStatement(sqlCupon);
                 PreparedStatement psAsignar = conn.prepareStatement(sqlAsignar)) {

                psCupon.setInt(1, idCampania);
                psCupon.setString(2, couponCode);
                psCupon.setInt(3, idEmployeeGenerator);

                try (ResultSet rs = psCupon.executeQuery()) {
                    if (rs.next()) {
                        int idCuponGenerado = rs.getInt(1);
                        psAsignar.setInt(1, idCuponGenerado);
                        psAsignar.setInt(2, idClient);
                        psAsignar.setInt(3, idEmployeeGenerator);
                        psAsignar.executeUpdate();
                    }
                }
                conn.commit();
                exito = true;
            } catch (SQLException e) {
                conn.rollback();
                e.printStackTrace();
            }
        } catch (SQLException e) { e.printStackTrace(); }
        return exito;
    }

    public List<CampaniaDTO> listarCampanias() {
        List<com.utp.model.dto.CampaniaDTO> lista = new ArrayList<>();
        String sql = "SELECT id_campania,nombre,porcentaje_descuento,estado,tipo_descuento,monto_descuento, "
                + "fecha_inicio::date fecha_inicio,fecha_fin::date fecha_fin FROM campania_descuento ORDER BY id_campania DESC";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                CampaniaDTO c = new CampaniaDTO();
                c.setIdCampania(rs.getInt("id_campania"));
                c.setNombre(rs.getString("nombre"));
                c.setPorcentajeDescuento(rs.getDouble("porcentaje_descuento"));
                c.setEstado(rs.getString("estado"));
                c.setTipoDescuento(rs.getString("tipo_descuento"));
                c.setMontoDescuento(rs.getDouble("monto_descuento"));
                c.setFechaInicio(rs.getDate("fecha_inicio").toLocalDate());
                c.setFechaFin(rs.getDate("fecha_fin").toLocalDate());
                lista.add(c);
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return lista;
    }

    public boolean editarCampania(int idCampania, String nombre, double porcentaje, String estado) {
        String sql = "UPDATE campania_descuento SET nombre = ?, porcentaje_descuento = ?, estado = ? WHERE id_campania = ?";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, nombre.trim());
            ps.setDouble(2, porcentaje);
            ps.setString(3, estado.trim().toLowerCase());
            ps.setInt(4, idCampania);

            return ps.executeUpdate() > 0;

        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    public boolean setCampaignState(int campaignId, String state, int adminId) {
        if (!("activa".equals(state) || "inactiva".equals(state))) return false;
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement("UPDATE campania_descuento SET estado=?,actualizado_por=?,actualizado_en=CURRENT_TIMESTAMP WHERE id_campania=?")) {
            ps.setString(1, state); ps.setInt(2, adminId); ps.setInt(3, campaignId);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) { return false; }
    }

    /** Elimina solo si no hay cupones vinculados; de lo contrario archiva la campaña. */
    public String deleteOrDeactivateCampaign(int campaignId, int adminId) {
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion()) {
            conn.setAutoCommit(false);
            try (PreparedStatement delete = conn.prepareStatement(
                    "DELETE FROM campania_descuento c WHERE c.id_campania=? AND NOT EXISTS "
                            + "(SELECT 1 FROM cupon k WHERE k.id_campania=c.id_campania)")) {
                delete.setInt(1, campaignId);
                if (delete.executeUpdate() == 1) { conn.commit(); return "deleted"; }
                try (PreparedStatement archive = conn.prepareStatement(
                        "UPDATE campania_descuento SET estado='inactiva',actualizado_por=?,actualizado_en=CURRENT_TIMESTAMP WHERE id_campania=?")) {
                    archive.setInt(1, adminId); archive.setInt(2, campaignId);
                    if (archive.executeUpdate() != 1) throw new SQLException("No existe la campaña");
                }
                conn.commit(); return "archived";
            } catch (SQLException e) { conn.rollback(); return "failed"; }
        } catch (SQLException | IllegalStateException e) { return "failed"; }
    }

    public boolean eliminarCampania(int idCampania) {
        String sql = "UPDATE campania_descuento SET estado = 'inactiva' WHERE id_campania = ?";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, idCampania);
            return ps.executeUpdate() > 0;

        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    public List<CategoryEntity> getCategories() throws SQLException {
        List<CategoryEntity> categories = new ArrayList<>();

        String sql = "SELECT id_categoria, nombre, descripcion, estado, fecha_creacion " +
                "FROM categoria c " +
                "WHERE c.estado = TRUE " +
                "AND NOT EXISTS (SELECT 1 FROM categoria_alias_catalogo_v3 ca WHERE ca.id_categoria_alias=c.id_categoria) " +
                "ORDER BY nombre";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                CategoryEntity category = new CategoryEntity();

                category.setIdCategory(rs.getInt("id_categoria"));
                category.setNameCategory(rs.getString("nombre"));
                category.setDescriptionCategory(rs.getString("descripcion"));
                category.setCategoryStatus(rs.getBoolean("estado"));
                category.setCreationDate(rs.getTimestamp("fecha_creacion"));

                categories.add(category);
            }
        }

        return categories;
    }


    public List<ProductTypeEntity> getProductTypes() throws SQLException {
        List<ProductTypeEntity> productTypes = new ArrayList<>();

        String sql = "SELECT id_tipo_producto, codigo, nombre, " +
                "requiere_datos_cliente, requiere_asignacion_inventario FROM tipo_producto " +
                "ORDER BY nombre";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                ProductTypeEntity type = new ProductTypeEntity();

                type.setIdProductType(rs.getInt("id_tipo_producto"));
                type.setCodeProductType(rs.getString("codigo"));
                type.setNameProductType(rs.getString("nombre"));
                type.setRequiresCustomerData(
                        rs.getBoolean("requiere_datos_cliente"));
                type.setInventoryAllocationRequired(
                        rs.getBoolean("requiere_asignacion_inventario"));

                productTypes.add(type);
            }
        }

        return productTypes;
    }

    public List<ProductEntity> getAllProductsForAdmin() throws SQLException {
        List<ProductEntity> products = new ArrayList<>();

        String sql = "SELECT p.id_producto, p.id_categoria, p.id_tipo_producto, tp.codigo AS codigo_tipo_producto, " +
                "p.nombre, p.descripcion, p.imagen_url, p.precio, " +
                "CASE WHEN COALESCE(i.cantidad_disponible,0) <= 0 AND p.estado IN ('publicado','agotado') THEN 'agotado' " +
                "WHEN p.estado='agotado' AND COALESCE(i.cantidad_disponible,0) > 0 THEN 'publicado' " +
                "ELSE p.estado END AS estado, p.division, p.duracion, p.requisitos_compra, " +
                "p.es_demo, p.venta_verificada, p.precio_referencial, p.destacado, " +
                "p.permite_compra_multiple, p.cantidad_minima, p.cantidad_maxima, " +
                "p.creado_por, p.fecha_creacion, p.fecha_actualizacion, p.notas_admin, " +
                "COALESCE(i.cantidad_disponible,0) AS cantidad_disponible, " +
                "pa.id_producto_canonico AS alias_canonico_id, canon.nombre AS alias_canonico_nombre " +
                "FROM producto p " +
                "JOIN tipo_producto tp ON tp.id_tipo_producto=p.id_tipo_producto " +
                "LEFT JOIN inventario i ON i.id_producto=p.id_producto " +
                "LEFT JOIN producto_alias_catalogo_v3 pa ON pa.id_producto_alias=p.id_producto " +
                "LEFT JOIN producto canon ON canon.id_producto=pa.id_producto_canonico " +
                "ORDER BY p.id_producto DESC";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                ProductEntity product = new ProductEntity();

                product.setIdProduct(rs.getInt("id_producto"));
                product.setIdCategory(rs.getInt("id_categoria"));
                product.setIdProductType(rs.getInt("id_tipo_producto"));
                product.setProductTypeCode(rs.getString("codigo_tipo_producto"));
                product.setName(rs.getString("nombre"));
                product.setDescription(rs.getString("descripcion"));
                product.setAdminNotes(rs.getString("notas_admin"));
                product.setUrlImage(rs.getString("imagen_url"));
                product.setDivision(rs.getString("division"));
                product.setDuration(rs.getString("duracion"));
                product.setPurchaseRequirements(rs.getString("requisitos_compra"));
                product.setDemoOnly(rs.getBoolean("es_demo"));
                product.setSaleVerified(rs.getBoolean("venta_verificada"));
                product.setReferencePrice(rs.getBoolean("precio_referencial"));
                product.setFeatured(rs.getBoolean("destacado"));
                product.setPrice(rs.getDouble("precio"));
                product.setProductStatus(
                        ProductStatus.valueOf(rs.getString("estado")));
                product.setAllowsMiltiplePurchases(
                        rs.getBoolean("permite_compra_multiple"));
                product.setMinimumQuantity(rs.getInt("cantidad_minima"));

                int maximumQuantity = rs.getInt("cantidad_maxima");
                product.setMacximumQuantity(
                        rs.wasNull() ? null : maximumQuantity);

                int createdBy = rs.getInt("creado_por");
                product.setCreatedBy(rs.wasNull() ? null : createdBy);

                product.setCreatedDate(rs.getTimestamp("fecha_creacion"));
                product.setUpdatedDate(rs.getTimestamp("fecha_actualizacion"));
                product.setStockAvailable(rs.getInt("cantidad_disponible"));
                int canonicalId = rs.getInt("alias_canonico_id");
                product.setAliasCanonicalId(rs.wasNull() ? null : canonicalId);
                product.setAliasCanonicalName(rs.getString("alias_canonico_nombre"));

                products.add(product);
            }
        }

        return products;
    }

    public boolean updateProduct(ProductEntity product) {
        if (product == null || product.getProductStatus() == null
                || (!isManuallySelectableStatus(product.getProductStatus())
                    && product.getProductStatus() != ProductStatus.agotado)
                || !Double.isFinite(product.getPrice()) || product.getPrice() < 0
                || product.getMinimumQuantity() < 1
                || (product.getMacximumQuantity() != null && product.getMacximumQuantity() < product.getMinimumQuantity())
                || product.isCatalogAlias()
                || (product.getProductStatus() == ProductStatus.publicado && product.getPrice() <= 0)) {
            return false;
        }
        String sql = "UPDATE producto AS p SET " +
                "id_categoria = ?, id_tipo_producto = ?, nombre = ?, descripcion = ?, notas_admin = ?, imagen_url = ?, " +
                "precio = ?, estado = ?, division = ?, duracion = ?, requisitos_compra = ?, es_demo = ?, " +
                "venta_verificada = ?, precio_referencial = ?, destacado = ?, permite_compra_multiple = ?, " +
                "cantidad_minima = ?, cantidad_maxima = ?, fecha_actualizacion = CURRENT_TIMESTAMP " +
                "WHERE p.id_producto = ? AND p.es_demo = ? " +
                "AND NOT EXISTS (SELECT 1 FROM producto_alias_catalogo_v3 pa WHERE pa.id_producto_alias=p.id_producto) " +
                "AND (? <> 'publicado' OR (? > 0 AND (? OR ? OR " + HAS_DEMO_INVENTORY_SQL + ")))";
        // "agotado" se deriva del inventario; el estado de negocio guardado sigue siendo publicado.
        String persistedStatus = product.getProductStatus() == ProductStatus.agotado
                ? ProductStatus.publicado.name() : product.getProductStatus().name();
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, product.getIdCategory());
            ps.setInt(2, product.getIdProductType());
            ps.setString(3, product.getName());
            ps.setString(4, product.getDescription());
            ps.setString(5, product.getAdminNotes());
            ps.setString(6, product.getUrlImage());
            ps.setDouble(7, product.getPrice());
            ps.setString(8, persistedStatus);
            ps.setString(9, product.getDivision());
            ps.setString(10, product.getDuration());
            ps.setString(11, product.getPurchaseRequirements());
            ps.setBoolean(12, product.isDemoOnly());
            ps.setBoolean(13, product.isSaleVerified());
            ps.setBoolean(14, product.isReferencePrice());
            ps.setBoolean(15, product.isFeatured());
            ps.setBoolean(16, product.isAllowsMiltiplePurchases());
            ps.setInt(17, product.getMinimumQuantity());
            if (product.getMacximumQuantity() == null) ps.setNull(18, java.sql.Types.INTEGER);
            else ps.setInt(18, product.getMacximumQuantity());
            ps.setInt(19, product.getIdProduct());
            ps.setBoolean(20, product.isDemoOnly());
            ps.setString(21, persistedStatus);
            ps.setDouble(22, product.getPrice());
            ps.setBoolean(23, product.isDemoOnly());
            ps.setBoolean(24, product.isSaleVerified());
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "No se actualizó el producto {0}; SQLState={1}",
                    new Object[]{product.getIdProduct(), e.getSQLState()});
            return false;
        }
    }

    public boolean setProductStatus(int idProduct, String status) {
        if (!("publicado".equals(status) || "pausado".equals(status))) return false;
        String sql = "UPDATE producto AS p SET estado=?,fecha_actualizacion=CURRENT_TIMESTAMP "
                + "WHERE p.id_producto=? AND NOT EXISTS "
                + "(SELECT 1 FROM producto_alias_catalogo_v3 a WHERE a.id_producto_alias=p.id_producto) "
                + "AND (?='pausado' OR (p.precio>0 AND (p.es_demo OR p.venta_verificada OR " + HAS_DEMO_INVENTORY_SQL + ")))";
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status); ps.setInt(2, idProduct); ps.setString(3, status);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "No se cambió el estado del producto {0}; SQLState={1}",
                    new Object[]{idProduct, e.getSQLState()});
            return false;
        }
    }

    public boolean pauseProduct(int idProduct) {
        String sql = "UPDATE producto SET " +
                "estado = 'pausado', " +
                "fecha_actualizacion = CURRENT_TIMESTAMP " +
                "WHERE id_producto = ?";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, idProduct);

            return ps.executeUpdate() > 0;

        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    /** Borra físicamente solo productos sin historial/cuentas; si ya se usaron, los pausa. */
    public String deleteOrPauseProduct(int idProduct) {
        String deleteSql = "DELETE FROM producto p WHERE p.id_producto = ? " +
                "AND NOT EXISTS (SELECT 1 FROM producto_alias_catalogo_v3 pa WHERE pa.id_producto_alias=p.id_producto OR pa.id_producto_canonico=p.id_producto) " +
                "AND NOT EXISTS (SELECT 1 FROM detalle_venta d WHERE d.id_producto = p.id_producto) " +
                "AND NOT EXISTS (SELECT 1 FROM cuenta_digital c WHERE c.id_producto = p.id_producto) " +
                "AND NOT EXISTS (SELECT 1 FROM producto_variante v WHERE v.id_producto=p.id_producto) " +
                "AND NOT EXISTS (SELECT 1 FROM inventario_movimiento m WHERE m.id_producto=p.id_producto) " +
                "AND NOT EXISTS (SELECT 1 FROM inventario_unidad_digital u WHERE u.id_producto=p.id_producto)";
        String pauseSql = "UPDATE producto SET estado = 'pausado', fecha_actualizacion = CURRENT_TIMESTAMP WHERE id_producto = ?";
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion()) {
            conn.setAutoCommit(false);
            try (PreparedStatement delete = conn.prepareStatement(deleteSql)) {
                delete.setInt(1, idProduct);
                if (delete.executeUpdate() > 0) {
                    conn.commit();
                    return "deleted";
                }
                try (PreparedStatement pause = conn.prepareStatement(pauseSql)) {
                    pause.setInt(1, idProduct);
                    boolean changed = pause.executeUpdate() > 0;
                    conn.commit();
                    return changed ? "paused" : "failed";
                }
            } catch (SQLException e) {
                conn.rollback();
                // Una referencia nueva/histórica siempre conserva el producto como pausado.
                try (Connection retry = ConnectionPostgresSQL.getInstancia().getConexion();
                     PreparedStatement pause = retry.prepareStatement(pauseSql)) {
                    pause.setInt(1, idProduct);
                    return pause.executeUpdate() > 0 ? "paused" : "failed";
                } catch (SQLException ignored) { return "failed"; }
            }
        } catch (SQLException e) {
            return "failed";
        }
    }

    /**
     * DAO + DTO: combina cupon con campania_descuento.
     * Asi la vista muestra codigo, porcentaje, limite de usos y estado.
     */
    public List<CuponDTO> listarCupones() {
        List<CuponDTO> lista = new ArrayList<>();
        String sql = "SELECT c.id_cupon,c.id_campania,c.codigo,c.estado,c.limite_usos,c.usos_por_cliente, " +
                "cd.nombre AS nombre_campania,cd.porcentaje_descuento,cd.tipo_descuento,cd.monto_descuento, " +
                "(SELECT COUNT(*) FROM venta v WHERE v.id_cupon=c.id_cupon AND v.estado NOT IN ('cancelada','reembolsada')) usos_realizados " +
                "FROM cupon c " +
                "INNER JOIN campania_descuento cd ON c.id_campania = cd.id_campania " +
                "ORDER BY c.id_cupon DESC";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                CuponDTO c = new CuponDTO();
                c.setIdCupon(rs.getInt("id_cupon"));
                c.setCodigo(rs.getString("codigo"));
                c.setEstado(rs.getString("estado"));

                int limite = rs.getInt("limite_usos");
                c.setLimiteUsos(rs.wasNull() ? null : limite);

                c.setNombreCampania(rs.getString("nombre_campania"));
                c.setPorcentajeDescuento(rs.getDouble("porcentaje_descuento"));
                c.setIdCampania(rs.getInt("id_campania"));
                c.setTipoDescuento(rs.getString("tipo_descuento"));
                c.setMontoDescuento(rs.getDouble("monto_descuento"));
                int perCustomer = rs.getInt("usos_por_cliente");
                c.setUsosPorCliente(rs.wasNull() ? null : perCustomer);
                long uses = rs.getLong("usos_realizados");
                c.setUsosRealizados(uses);
                c.setUsosRestantes(rs.getObject("limite_usos") == null ? -1L : Math.max(0L, rs.getInt("limite_usos") - uses));
                lista.add(c);
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return lista;
    }

    /**
     * REGLA RN12: un cupon se registra vinculado a una campana.
     * El codigo se guarda en mayusculas y puede tener un limite de usos.
     * La creacion no verifica aqui la fecha/estado de la campana asociada.
     */
    /**
     * RN12 (aplicado al pago): devuelve el cupón solo si está activo, su campaña
     * está activa y vigente por fechas, y no superó su límite de usos.
     */
    public CuponDTO findValidCoupon(String code) {
        return findValidCoupon(code, null);
    }

    public CuponDTO findValidCoupon(String code, Integer clientId) {
        if (code == null || code.isBlank()) return null;
        String sql = "SELECT c.id_cupon, c.codigo, c.estado, c.limite_usos, " +
                "c.usos_por_cliente,c.requiere_asignacion,cd.monto_minimo,cd.descuento_maximo, " +
                "cd.nombre AS nombre_campania,cd.porcentaje_descuento,cd.tipo_descuento,cd.monto_descuento " +
                "FROM cupon c INNER JOIN campania_descuento cd ON cd.id_campania = c.id_campania " +
                "WHERE UPPER(c.codigo) = UPPER(?) AND c.estado = 'activo' AND cd.estado = 'activa' " +
                "AND CURRENT_TIMESTAMP BETWEEN cd.fecha_inicio AND cd.fecha_fin " +
                "AND (c.limite_usos IS NULL OR c.limite_usos > " +
                "(SELECT COUNT(*) FROM venta v WHERE v.id_cupon = c.id_cupon AND v.estado NOT IN ('cancelada','reembolsada'))) " +
                "AND (c.usos_por_cliente IS NULL OR c.usos_por_cliente > " +
                "(SELECT COUNT(*) FROM venta v WHERE v.id_cupon=c.id_cupon AND v.id_cliente=? AND v.estado NOT IN ('cancelada','reembolsada'))) " +
                "AND (c.requiere_asignacion=FALSE OR EXISTS (SELECT 1 FROM cupon_asignado ca WHERE ca.id_cupon=c.id_cupon AND ca.id_cliente=?))";
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, code.trim());
            if (clientId == null) {
                ps.setNull(2, java.sql.Types.INTEGER);
                ps.setNull(3, java.sql.Types.INTEGER);
            } else {
                ps.setInt(2, clientId);
                ps.setInt(3, clientId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    CuponDTO c = new CuponDTO();
                    c.setIdCupon(rs.getInt("id_cupon"));
                    c.setCodigo(rs.getString("codigo"));
                    c.setEstado(rs.getString("estado"));
                    int limite = rs.getInt("limite_usos");
                    c.setLimiteUsos(rs.wasNull() ? null : limite);
                    c.setNombreCampania(rs.getString("nombre_campania"));
                    c.setPorcentajeDescuento(rs.getDouble("porcentaje_descuento"));
                    c.setTipoDescuento(rs.getString("tipo_descuento"));
                    c.setMontoDescuento(rs.getDouble("monto_descuento"));
                    int perCustomer = rs.getInt("usos_por_cliente");
                    c.setUsosPorCliente(rs.wasNull() ? null : perCustomer);
                    c.setRequiereAsignacion(rs.getBoolean("requiere_asignacion"));
                    c.setMontoMinimo(rs.getDouble("monto_minimo"));
                    double maxDiscount = rs.getDouble("descuento_maximo");
                    c.setDescuentoMaximo(rs.wasNull() ? null : maxDiscount);
                    return c;
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return null;
    }

    public boolean generarCupon(int idCampania, String codigo, Integer limiteUsos, int idAdmin) {
        // =======================================================
        // RN12 - CUPON DE UNA CAMPANA (IMPLEMENTADA)
        // Se almacena codigo, campana, estado y limite opcional.
        // PARA DECIR: "El cupon se relaciona con una promocion".
        // NO se verifica aqui vigencia ni se descuenta del carrito.
        // =======================================================
        return generarCupon(idCampania, codigo, limiteUsos, null, idAdmin);
    }

    public boolean generarCupon(int idCampania, String codigo, Integer limiteUsos,
                                Integer perCustomerLimit, int idAdmin) {
        if (codigo == null || !codigo.matches("[A-Za-z0-9_-]{3,40}")
                || (limiteUsos != null && limiteUsos <= 0)
                || (perCustomerLimit != null && perCustomerLimit <= 0)) return false;
        String sql = "INSERT INTO cupon (id_campania,codigo,limite_usos,usos_por_cliente,creado_por,estado) VALUES (?,?,?,?,?,'activo')";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, idCampania);
            ps.setString(2, codigo.trim().toUpperCase());

            if (limiteUsos != null && limiteUsos > 0) {
                ps.setInt(3, limiteUsos);
            } else {
                ps.setNull(3, java.sql.Types.INTEGER);
            }
            if (perCustomerLimit == null) ps.setNull(4, java.sql.Types.INTEGER); else ps.setInt(4, perCustomerLimit);
            ps.setInt(5, idAdmin);

            return ps.executeUpdate() > 0;

        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    public boolean editarCupon(int idCupon, String codigo, Integer limiteUsos, String estado) {
        return editarCupon(idCupon, codigo, limiteUsos, null, estado, 0);
    }

    public boolean editarCupon(int idCupon, String codigo, Integer limiteUsos,
                               Integer perCustomerLimit, String estado, int adminId) {
        if (codigo == null || !codigo.matches("[A-Za-z0-9_-]{3,40}")
                || (limiteUsos != null && limiteUsos <= 0)
                || (perCustomerLimit != null && perCustomerLimit <= 0)
                || !("activo".equals(estado) || "inactivo".equals(estado))) return false;
        String sql = "UPDATE cupon SET codigo=?,limite_usos=?,usos_por_cliente=?,estado=?,actualizado_por=?,actualizado_en=CURRENT_TIMESTAMP WHERE id_cupon=?";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, codigo.trim().toUpperCase(java.util.Locale.ROOT));

            if (limiteUsos != null && limiteUsos > 0) {
                ps.setInt(2, limiteUsos);
            } else {
                ps.setNull(2, java.sql.Types.INTEGER);
            }

            if (perCustomerLimit == null) ps.setNull(3, java.sql.Types.INTEGER); else ps.setInt(3, perCustomerLimit);
            ps.setString(4, estado);
            if (adminId <= 0) ps.setNull(5, java.sql.Types.INTEGER); else ps.setInt(5, adminId);
            ps.setInt(6, idCupon);

            return ps.executeUpdate() > 0;

        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    public boolean eliminarCupon(int idCupon) {
        String sql = "UPDATE cupon SET estado = 'inactivo' WHERE id_cupon = ?";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, idCupon);
            return ps.executeUpdate() > 0;

        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    /** Borra solo cupones sin ventas ni asignaciones; archiva los que ya forman parte de historial. */
    public String deleteOrDeactivateCoupon(int couponId, int adminId) {
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion()) {
            conn.setAutoCommit(false);
            try (PreparedStatement delete = conn.prepareStatement(
                    "DELETE FROM cupon c WHERE c.id_cupon=? AND NOT EXISTS (SELECT 1 FROM venta v WHERE v.id_cupon=c.id_cupon) "
                            + "AND NOT EXISTS (SELECT 1 FROM cupon_asignado a WHERE a.id_cupon=c.id_cupon)")) {
                delete.setInt(1, couponId);
                if (delete.executeUpdate() == 1) { conn.commit(); return "deleted"; }
                try (PreparedStatement archive = conn.prepareStatement(
                        "UPDATE cupon SET estado='inactivo',actualizado_por=?,actualizado_en=CURRENT_TIMESTAMP WHERE id_cupon=?")) {
                    archive.setInt(1, adminId); archive.setInt(2, couponId);
                    if (archive.executeUpdate() != 1) throw new SQLException("No existe el cupón");
                }
                conn.commit(); return "archived";
            } catch (SQLException e) { conn.rollback(); return "failed"; }
        } catch (SQLException | IllegalStateException e) { return "failed"; }
    }
}
