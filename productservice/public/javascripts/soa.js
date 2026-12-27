(() => {
  "use strict";

  const API = {
    auth: "http://localhost:9000",
    products: window.location.origin,
    orders: "http://localhost:9002",
    reports: "http://localhost:9003"
  };
  const TOKEN_KEY = "soa_access_token";
  const state = {
    token: localStorage.getItem(TOKEN_KEY) || "",
    username: "",
    role: "",
    page: "overview",
    products: [],
    orders: [],
    orderItems: [],
    orderReports: [],
    productReports: [],
    users: [],
    cart: [],
    editingOrderId: null,
    loaded: { products: false, orders: false, reports: false, users: false },
    errors: {}
  };

  class ApiError extends Error {
    constructor(message, status) {
      super(message);
      this.status = status;
    }
  }

  const byId = (id) => document.getElementById(id);

  async function api(base, path, options = {}) {
    const headers = new Headers(options.headers || {});
    headers.set("Accept", "application/json");
    if (state.token && options.auth !== false) {
      headers.set("Authorization", `Bearer ${state.token}`);
    }
    let body;
    if (options.body !== undefined) {
      headers.set("Content-Type", "application/json");
      body = JSON.stringify(options.body);
    }

    const response = await fetch(`${base}${path}`, {
      method: options.method || "GET",
      headers,
      body
    });
    const text = await response.text();
    let result = null;
    if (text) {
      try {
        result = JSON.parse(text);
      } catch {
        result = text;
      }
    }
    if (!response.ok) {
      const message = result && typeof result === "object"
        ? result.error || result.message
        : null;
      if (response.status === 401 && options.auth !== false && state.token) {
        state.token = "";
        state.username = "";
        state.role = "";
        localStorage.removeItem(TOKEN_KEY);
        showLogin("Phiên đăng nhập đã hết hạn hoặc bị thu hồi. Vui lòng đăng nhập lại.");
      }
      throw new ApiError(message || `Yêu cầu thất bại (HTTP ${response.status})`, response.status);
    }
    return result;
  }

  function asArray(value, label) {
    if (!Array.isArray(value)) {
      throw new Error(`Dữ liệu ${label} từ service không đúng định dạng.`);
    }
    return value;
  }

  function errorMessage(error) {
    if (error instanceof ApiError) return error.message;
    if (error instanceof TypeError) {
      return "Không kết nối được service. Kiểm tra service đang chạy và cấu hình CORS.";
    }
    return error && error.message ? error.message : "Đã xảy ra lỗi không xác định.";
  }

  function escapeHtml(value) {
    return String(value == null ? "" : value).replace(/[&<>"']/g, (character) => ({
      "&": "&amp;",
      "<": "&lt;",
      ">": "&gt;",
      "\"": "&quot;",
      "'": "&#39;"
    })[character]);
  }

  function money(value) {
    const amount = Number(value);
    if (!Number.isFinite(amount)) return "—";
    return `${new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 }).format(amount)} đ`;
  }

  function dateTime(value) {
    if (!value) return "—";
    const date = new Date(value);
    return Number.isNaN(date.getTime()) ? "—" : date.toLocaleString("vi-VN");
  }

  function statusLabel(status) {
    const value = String(status || "").toLowerCase();
    const labels = { pending: "Chờ xử lý", completed: "Hoàn thành", cancelled: "Đã hủy" };
    return `<span class="status status-${escapeHtml(value)}">${labels[value] || escapeHtml(status || "Không rõ")}</span>`;
  }

  function toast(message, type = "success") {
    const region = byId("toastRegion");
    const item = document.createElement("div");
    item.className = `toast ${type === "error" ? "toast-error" : "toast-success"}`;
    item.textContent = message;
    region.append(item);
    window.setTimeout(() => item.remove(), 5200);
  }

  function showLoginError(message) {
    const error = byId("loginError");
    error.textContent = message;
    error.hidden = !message;
  }

  function showFormError(id, message) {
    const error = byId(id);
    error.textContent = message;
    error.hidden = !message;
  }

  function showWorkspace() {
    byId("loginView").hidden = true;
    byId("workspace").hidden = false;
    byId("currentUser").textContent = `${state.username || "Đã đăng nhập"} · ${state.role === "admin" ? "Quản trị viên" : "Nhân viên"}`;
    document.querySelectorAll("[data-admin-only]").forEach((element) => {
      element.hidden = state.role !== "admin";
    });
  }

  function showLogin(message = "") {
    byId("workspace").hidden = true;
    byId("loginView").hidden = false;
    showLoginError(message);
  }

  async function loadProducts() {
    try {
      state.products = asArray(await api(API.products, "/products"), "sản phẩm");
      state.loaded.products = true;
      state.errors.products = "";
    } catch (error) {
      state.errors.products = errorMessage(error);
      throw error;
    } finally {
      renderProducts();
      renderProductOptions();
      renderDashboard();
      renderReportOrderOptions();
    }
  }

  async function loadOrders() {
    try {
      const [orders, items] = await Promise.all([
        api(API.orders, "/orders"),
        api(API.orders, "/order_items")
      ]);
      state.orders = asArray(orders, "đơn hàng");
      state.orderItems = asArray(items, "chi tiết đơn hàng");
      state.loaded.orders = true;
      state.errors.orders = "";
    } catch (error) {
      state.errors.orders = errorMessage(error);
      throw error;
    } finally {
      renderOrders();
      renderRecentOrders();
      renderDashboard();
      renderReportOrderOptions();
    }
  }

  async function loadReports() {
    try {
      const [orderReports, productReports] = await Promise.all([
        api(API.reports, "/reports/orders"),
        api(API.reports, "/reports/products")
      ]);
      state.orderReports = asArray(orderReports, "báo cáo đơn hàng");
      state.productReports = asArray(productReports, "báo cáo sản phẩm");
      state.loaded.reports = true;
      state.errors.reports = "";
    } catch (error) {
      state.errors.reports = errorMessage(error);
      throw error;
    } finally {
      renderReports();
      renderDashboard();
      renderOrders();
      renderReportOrderOptions();
    }
  }

  async function loadUsers() {
    try {
      state.users = asArray(await api(API.auth, "/users"), "tài khoản");
      state.loaded.users = true;
      state.errors.users = "";
    } catch (error) {
      state.errors.users = errorMessage(error);
      throw error;
    } finally {
      renderUsers();
    }
  }

  async function loadAll() {
    const tasks = [
      ["products", "Không tải được danh sách sản phẩm"],
      ["orders", "Không tải được đơn hàng"],
      ["reports", "Không tải được báo cáo"]
    ];
    let hasErrors = false;
    await Promise.all(tasks.map(async ([key, label]) => {
      try {
        if (key === "products") await loadProducts();
        if (key === "orders") await loadOrders();
        if (key === "reports") await loadReports();
      } catch (error) {
        hasErrors = true;
        toast(`${label}: ${errorMessage(error)}`, "error");
      }
    }));
    renderDashboard();
    return !hasErrors;
  }

  function renderDashboard() {
    byId("metricProducts").textContent = state.loaded.products ? state.products.length : "—";
    byId("metricPending").textContent = state.loaded.orders
      ? state.orders.filter((order) => order.status === "pending").length
      : "—";
    byId("metricRevenue").textContent = state.loaded.reports
      ? money(state.orderReports.reduce((sum, report) => sum + Number(report.total_revenue || 0), 0))
      : "—";
    byId("metricProfit").textContent = state.loaded.reports
      ? money(state.orderReports.reduce((sum, report) => sum + Number(report.total_profit || 0), 0))
      : "—";

    if (!state.loaded.products) {
      byId("stockSummary").innerHTML = `<p class="empty-state">${escapeHtml(state.errors.products || "Đang tải dữ liệu kho.")}</p>`;
    } else {
      const lowStock = state.products
        .filter((product) => Number(product.quantity) <= 5)
        .sort((left, right) => Number(left.quantity) - Number(right.quantity))
        .slice(0, 6);
      byId("stockSummary").innerHTML = lowStock.length
        ? lowStock.map((product) => {
          const quantity = Number(product.quantity);
          const level = quantity <= 0 ? "stock-zero" : quantity <= 2 ? "stock-low" : "stock-good";
          return `<div class="stock-item"><span>${escapeHtml(product.name)}</span><strong class="${level}">${quantity} sản phẩm</strong></div>`;
        }).join("")
        : `<p class="empty-state">Tồn kho đang ở mức ổn định.</p>`;
    }
  }

  function renderRecentOrders() {
    const body = byId("recentOrdersBody");
    if (!state.loaded.orders) {
      body.innerHTML = `<tr><td colspan="5">${escapeHtml(state.errors.orders || "Đang tải đơn hàng.")}</td></tr>`;
      return;
    }
    const orders = [...state.orders]
      .sort((left, right) => new Date(right.created_at || 0) - new Date(left.created_at || 0))
      .slice(0, 5);
    body.innerHTML = orders.length ? orders.map((order) => `
      <tr>
        <td class="table-primary">#${escapeHtml(order.id)}</td>
        <td>${escapeHtml(order.customer_name)}<span class="table-secondary">${escapeHtml(order.customer_email)}</span></td>
        <td>${escapeHtml(dateTime(order.created_at))}</td>
        <td>${escapeHtml(money(order.total_amount))}</td>
        <td>${statusLabel(order.status)}</td>
      </tr>`).join("") : `<tr><td colspan="5" class="empty-state">Chưa có đơn hàng.</td></tr>`;
  }

  function renderProducts() {
    const body = byId("productsBody");
    const empty = byId("productsEmpty");
    if (!state.loaded.products) {
      body.innerHTML = `<tr><td colspan="6">${escapeHtml(state.errors.products || "Đang tải sản phẩm.")}</td></tr>`;
      empty.hidden = true;
      return;
    }
    const query = byId("productSearch").value.trim().toLowerCase();
    const products = state.products.filter((product) =>
      String(product.name || "").toLowerCase().includes(query) || String(product.id).includes(query)
    );
    empty.hidden = products.length > 0;
    body.innerHTML = products.map((product) => {
      const quantity = Number(product.quantity);
      const stockClass = quantity <= 0 ? "is-empty" : quantity <= 5 ? "is-low" : "";
      return `<tr>
        <td><span class="table-primary">${escapeHtml(product.name)}</span><span class="table-secondary">Mã SP-${escapeHtml(product.id)}</span></td>
        <td>${escapeHtml(money(product.price))}</td>
        <td>${escapeHtml(money(product.cost))}</td>
        <td><span class="stock-count ${stockClass}">${quantity}</span></td>
        <td>${escapeHtml(dateTime(product.updated_at))}</td>
        <td><div class="row-actions">
          <button class="row-button" type="button" data-action="edit-product" data-id="${escapeHtml(product.id)}">Sửa</button>
          ${state.role === "admin" ? `<button class="row-button row-button-danger" type="button" data-action="delete-product" data-id="${escapeHtml(product.id)}">Xóa</button>` : ""}
        </div></td>
      </tr>`;
    }).join("");
    if (products.length === 0) body.innerHTML = "";
  }

  function orderIsReportable(order) {
    if (order.status !== "completed") return false;
    const items = state.orderItems.filter((item) => Number(item.order_id) === Number(order.id));
    if (!items.length) return false;
    const report = state.orderReports.find((item) => Number(item.order_id) === Number(order.id));
    if (!report) return true;
    const productIds = new Set(items.map((item) => Number(item.product_id)));
    const reportedProductIds = new Set(state.productReports
      .filter((item) => Number(item.order_report_id) === Number(report.id))
      .map((item) => Number(item.product_id)));
    return [...productIds].some((id) => !reportedProductIds.has(id));
  }

  function reportForOrder(orderId) {
    return state.orderReports.find((report) => Number(report.order_id) === Number(orderId));
  }

  function renderOrders() {
    const body = byId("ordersBody");
    const empty = byId("ordersEmpty");
    if (!state.loaded.orders) {
      body.innerHTML = `<tr><td colspan="6">${escapeHtml(state.errors.orders || "Đang tải đơn hàng.")}</td></tr>`;
      empty.hidden = true;
      return;
    }
    const filter = byId("orderStatusFilter").value;
    const orders = [...state.orders]
      .filter((order) => filter === "all" || order.status === filter)
      .sort((left, right) => Number(right.id) - Number(left.id));
    empty.hidden = orders.length > 0;
    body.innerHTML = orders.map((order) => {
      const isPending = order.status === "pending";
      const hasItems = state.orderItems.some((item) => Number(item.order_id) === Number(order.id));
      const report = reportForOrder(order.id);
      let actions = `<button class="row-button" type="button" data-action="view-order" data-id="${escapeHtml(order.id)}">Chi tiết</button>`;
      if (isPending) {
        actions += hasItems
          ? `<button class="row-button" type="button" data-action="complete-order" data-id="${escapeHtml(order.id)}">Hoàn tất</button>`
          : `<button class="row-button" type="button" title="Thêm ít nhất một sản phẩm trước khi hoàn tất" disabled>Hoàn tất</button>`;
        actions += `<button class="row-button row-button-danger" type="button" data-action="cancel-order" data-id="${escapeHtml(order.id)}">Hủy</button>`;
        if (state.role === "admin") {
          actions += `<button class="row-button row-button-danger" type="button" data-action="delete-order" data-id="${escapeHtml(order.id)}">Xóa</button>`;
        }
      } else if (order.status === "completed") {
        actions += report
          ? `<button class="row-button" type="button" data-action="view-report" data-id="${escapeHtml(order.id)}" ${orderIsReportable(order) ? "" : "disabled"}>${orderIsReportable(order) ? "Bổ sung BC" : "Đã lập BC"}</button>`
          : hasItems
            ? `<button class="row-button" type="button" data-action="view-report" data-id="${escapeHtml(order.id)}">Lập báo cáo</button>`
            : `<button class="row-button" type="button" title="Đơn hàng chưa có sản phẩm" disabled>Lập báo cáo</button>`;
      }
      return `<tr>
        <td class="table-primary">#${escapeHtml(order.id)}</td>
        <td>${escapeHtml(order.customer_name)}<span class="table-secondary">${escapeHtml(order.customer_email)}</span></td>
        <td>${escapeHtml(dateTime(order.created_at))}</td>
        <td>${escapeHtml(money(order.total_amount))}</td>
        <td>${statusLabel(order.status)}</td>
        <td><div class="row-actions">${actions}</div></td>
      </tr>`;
    }).join("");
    if (orders.length === 0) body.innerHTML = "";
  }

  function renderReports() {
    const orderBody = byId("orderReportsBody");
    const productBody = byId("productReportsBody");
    if (!state.loaded.reports) {
      const message = escapeHtml(state.errors.reports || "Đang tải báo cáo.");
      orderBody.innerHTML = `<tr><td colspan="7">${message}</td></tr>`;
      productBody.innerHTML = `<tr><td colspan="8">${message}</td></tr>`;
      byId("orderReportsEmpty").hidden = true;
      byId("productReportsEmpty").hidden = true;
      return;
    }
    const orders = [...state.orderReports].sort((left, right) => Number(right.id) - Number(left.id));
    const products = [...state.productReports].sort((left, right) => Number(right.id) - Number(left.id));
    byId("orderReportsEmpty").hidden = orders.length > 0;
    byId("productReportsEmpty").hidden = products.length > 0;
    orderBody.innerHTML = orders.map((report) => `<tr>
      <td class="table-primary">#${escapeHtml(report.id)}</td>
      <td>#${escapeHtml(report.order_id)}</td>
      <td>${escapeHtml(money(report.total_revenue))}</td>
      <td>${escapeHtml(money(report.total_cost))}</td>
      <td class="table-primary">${escapeHtml(money(report.total_profit))}</td>
      <td>${escapeHtml(dateTime(report.created_at))}</td>
      <td>${state.role === "admin" ? `<button class="row-button row-button-danger" type="button" data-action="delete-order-report" data-id="${escapeHtml(report.id)}">Xóa</button>` : ""}</td>
    </tr>`).join("");
    productBody.innerHTML = products.map((report) => {
      const product = state.products.find((item) => Number(item.id) === Number(report.product_id));
      return `<tr>
        <td class="table-primary">#${escapeHtml(report.id)}</td>
        <td>${escapeHtml(product ? product.name : `Sản phẩm #${report.product_id}`)}</td>
        <td>${escapeHtml(report.total_sold)}</td>
        <td>${escapeHtml(report.current_stock)}</td>
        <td>${escapeHtml(money(report.revenue))}</td>
        <td>${escapeHtml(money(report.cost))}</td>
        <td class="table-primary">${escapeHtml(money(report.profit))}</td>
        <td>${state.role === "admin" ? `<button class="row-button row-button-danger" type="button" data-action="delete-product-report" data-id="${escapeHtml(report.id)}">Xóa</button>` : ""}</td>
      </tr>`;
    }).join("");
    if (!orders.length) orderBody.innerHTML = "";
    if (!products.length) productBody.innerHTML = "";
  }

  function renderUsers() {
    const body = byId("usersBody");
    const empty = byId("usersEmpty");
    if (!state.loaded.users) {
      body.innerHTML = `<tr><td colspan="4">${escapeHtml(state.errors.users || "Đang tải tài khoản.")}</td></tr>`;
      empty.hidden = true;
      return;
    }
    empty.hidden = state.users.length > 0;
    body.innerHTML = state.users.map((user) => {
      const isCurrentUser = String(user.username).toLowerCase() === state.username.toLowerCase();
      return `<tr>
        <td class="table-primary">${escapeHtml(user.username)}</td>
        <td><select class="select-input role-select" data-user-role="${escapeHtml(user.id)}" ${isCurrentUser ? "disabled" : ""}>
          <option value="admin" ${user.role === "admin" ? "selected" : ""}>Quản trị viên</option>
          <option value="staff" ${user.role === "staff" ? "selected" : ""}>Nhân viên</option>
        </select></td>
        <td>${escapeHtml(dateTime(user.created_at))}</td>
        <td>${isCurrentUser
          ? `<span class="table-secondary">Tài khoản đang dùng</span>`
          : `<button class="row-button" type="button" data-action="save-role" data-id="${escapeHtml(user.id)}">Lưu quyền</button>`}</td>
      </tr>`;
    }).join("");
    if (!state.users.length) body.innerHTML = "";
  }

  function renderProductOptions() {
    const select = byId("cartProduct");
    if (!select) return;
    const available = state.products.filter((product) => Number(product.quantity) > 0);
    select.innerHTML = available.length
      ? available.map((product) => `<option value="${escapeHtml(product.id)}">${escapeHtml(product.name)} · còn ${escapeHtml(product.quantity)} · ${escapeHtml(money(product.price))}</option>`).join("")
      : `<option value="">Không có sản phẩm còn hàng</option>`;
    byId("addCartItemButton").disabled = available.length === 0;
  }

  function renderReportOrderOptions() {
    const select = byId("reportOrderSelect");
    if (!select) return;
    const eligible = state.orders.filter(orderIsReportable);
    select.innerHTML = eligible.length
      ? eligible.map((order) => `<option value="${escapeHtml(order.id)}">Đơn #${escapeHtml(order.id)} · ${escapeHtml(order.customer_name)}</option>`).join("")
      : `<option value="">Không có đơn hoàn thành cần lập báo cáo</option>`;
    byId("generateReportButton").disabled = eligible.length === 0;
  }

  function switchPage(page) {
    if (page === "users" && state.role !== "admin") {
      toast("Chỉ quản trị viên được quản lý tài khoản.", "error");
      page = "overview";
    }
    state.page = page;
    const meta = {
      overview: ["BẢNG ĐIỀU KHIỂN", "Tổng quan", "Tình hình bán hàng của bạn hôm nay."],
      products: ["QUẢN LÝ KHO", "Sản phẩm", "Quản lý thông tin và số lượng hàng hóa."],
      orders: ["BÁN HÀNG", "Đơn hàng", "Tạo đơn, theo dõi trạng thái và cập nhật chi tiết."],
      reports: ["PHÂN TÍCH", "Báo cáo", "Tổng hợp doanh thu, giá vốn và lợi nhuận."],
      users: ["QUẢN TRỊ", "Tài khoản", "Quản lý vai trò truy cập hệ thống."]
    }[page] || ["BẢNG ĐIỀU KHIỂN", "Tổng quan", ""];
    byId("pageEyebrow").textContent = meta[0];
    byId("pageTitle").textContent = meta[1];
    byId("pageSubtitle").textContent = meta[2];
    document.querySelectorAll("[data-page-section]").forEach((section) => {
      section.hidden = section.dataset.pageSection !== page;
    });
    document.querySelectorAll(".nav-link").forEach((link) => {
      link.classList.toggle("is-active", link.dataset.pageLink === page);
    });
    if (page === "products" && !state.loaded.products) loadProducts().catch((error) => toast(errorMessage(error), "error"));
    if (page === "orders" && !state.loaded.orders) loadOrders().catch((error) => toast(errorMessage(error), "error"));
    if (page === "reports" && !state.loaded.reports) loadReports().catch((error) => toast(errorMessage(error), "error"));
    if (page === "users" && !state.loaded.users) loadUsers().catch((error) => toast(errorMessage(error), "error"));
  }

  function openProductDialog(product = null) {
    byId("productForm").reset();
    byId("productId").value = product ? product.id : "";
    byId("productDialogTitle").textContent = product ? "Cập nhật sản phẩm" : "Thêm sản phẩm";
    byId("productName").value = product ? product.name : "";
    byId("productDescription").value = product ? product.description || "" : "";
    byId("productPrice").value = product ? product.price : "";
    byId("productCost").value = product ? product.cost : "";
    byId("productQuantity").value = product ? product.quantity : "0";
    showFormError("productFormError", "");
    byId("productDialog").showModal();
  }

  async function saveProduct(event) {
    event.preventDefault();
    const id = byId("productId").value;
    const product = {
      name: byId("productName").value.trim(),
      description: byId("productDescription").value.trim(),
      price: Number(byId("productPrice").value),
      cost: Number(byId("productCost").value),
      quantity: Number(byId("productQuantity").value)
    };
    const submit = event.submitter;
    submit.disabled = true;
    showFormError("productFormError", "");
    try {
      await api(API.products, id ? `/products/${id}` : "/products", {
        method: id ? "PUT" : "POST",
        body: product
      });
      byId("productDialog").close();
      await loadProducts();
      renderDashboard();
      toast(id ? "Đã cập nhật sản phẩm." : "Đã thêm sản phẩm.");
    } catch (error) {
      showFormError("productFormError", errorMessage(error));
    } finally {
      submit.disabled = false;
    }
  }

  function addCartItem() {
    const productId = Number(byId("cartProduct").value);
    const quantity = Number(byId("cartQuantity").value);
    const product = state.products.find((item) => Number(item.id) === productId);
    if (!product || !Number.isInteger(quantity) || quantity < 1) {
      showFormError("orderFormError", "Chọn sản phẩm và số lượng hợp lệ.");
      return;
    }
    const current = state.cart.find((item) => Number(item.product_id) === productId);
    const nextQuantity = quantity + (current ? current.quantity : 0);
    if (nextQuantity > Number(product.quantity)) {
      showFormError("orderFormError", `Tồn kho "${product.name}" hiện chỉ còn ${product.quantity}.`);
      return;
    }
    if (current) current.quantity = nextQuantity;
    else state.cart.push({ product_id: productId, quantity, name: product.name, price: Number(product.price) });
    showFormError("orderFormError", "");
    byId("cartQuantity").value = "1";
    renderCart();
  }

  function renderCart() {
    const container = byId("cartItems");
    container.innerHTML = state.cart.map((item) => `
      <div class="cart-line">
        <span class="cart-line-name">${escapeHtml(item.name)}</span>
        <span>× ${escapeHtml(item.quantity)}</span>
        <span>${escapeHtml(money(item.price * item.quantity))}</span>
        <button class="cart-remove" type="button" data-action="remove-cart-item" data-id="${escapeHtml(item.product_id)}">Bỏ</button>
      </div>`).join("");
    const total = state.cart.reduce((sum, item) => sum + item.price * item.quantity, 0);
    byId("cartTotal").textContent = money(total);
  }

  async function submitOrder(event) {
    event.preventDefault();
    showFormError("orderFormError", "");
    if (!state.cart.length) {
      showFormError("orderFormError", "Hãy thêm ít nhất một sản phẩm vào đơn.");
      return;
    }
    const submit = byId("submitOrderButton");
    submit.disabled = true;
    let orderId = null;
    try {
      const created = await api(API.orders, "/orders", {
        method: "POST",
        body: {
          customer_name: byId("customerName").value.trim(),
          customer_email: byId("customerEmail").value.trim()
        }
      });
      orderId = created && created.id;
      if (!orderId) throw new Error("OrderService không trả về mã đơn hàng.");
      try {
        for (const item of state.cart) {
          await api(API.orders, "/order_items", {
            method: "POST",
            body: { order_id: orderId, product_id: item.product_id, quantity: item.quantity }
          });
        }
      } catch (itemError) {
        try {
          await api(API.orders, `/orders/${orderId}`, { method: "DELETE" });
        } catch (rollbackError) {
          throw new Error(`Không thêm được sản phẩm: ${errorMessage(itemError)} Không thể tự xóa đơn #${orderId}: ${errorMessage(rollbackError)}. Hãy kiểm tra đơn trong danh sách.`);
        }
        throw new Error(`Không thêm được sản phẩm: ${errorMessage(itemError)} Đơn #${orderId} đã được xóa và tồn kho được hoàn lại.`);
      }
      byId("orderDialog").close();
      state.cart = [];
      await Promise.all([loadProducts(), loadOrders()]);
      toast(`Đã tạo đơn hàng #${orderId}.`);
    } catch (error) {
      showFormError("orderFormError", errorMessage(error));
    } finally {
      submit.disabled = false;
    }
  }

  async function refreshAfterOrderChange() {
    await Promise.all([loadProducts(), loadOrders()]);
    renderDashboard();
  }

  async function updateOrderStatus(id, status) {
    const label = status === "completed" ? "hoàn tất" : "hủy";
    if (!window.confirm(`Bạn muốn ${label} đơn hàng #${id}?`)) return;
    try {
      await api(API.orders, `/orders/${id}`, { method: "PUT", body: { status } });
      await refreshAfterOrderChange();
      toast(status === "completed" ? "Đơn hàng đã hoàn tất." : "Đơn hàng đã được hủy, tồn kho được hoàn lại.");
    } catch (error) {
      toast(errorMessage(error), "error");
    }
  }

  async function deleteOrder(id) {
    if (!window.confirm(`Xóa đơn chờ #${id}? Thao tác này sẽ hoàn lại tồn kho.`)) return;
    try {
      await api(API.orders, `/orders/${id}`, { method: "DELETE" });
      await refreshAfterOrderChange();
      toast(`Đã xóa đơn #${id}.`);
    } catch (error) {
      toast(errorMessage(error), "error");
    }
  }

  function openOrderDetails(id) {
    const order = state.orders.find((item) => Number(item.id) === Number(id));
    if (!order) {
      toast("Không tìm thấy đơn hàng trong dữ liệu hiện tại.", "error");
      return;
    }
    const items = state.orderItems.filter((item) => Number(item.order_id) === Number(id));
    const isPending = order.status === "pending";
    byId("orderDetailTitle").textContent = `Đơn hàng #${order.id}`;
    byId("orderDetailContent").innerHTML = `
      <div class="detail-meta">
        <div><span>Khách hàng</span><strong>${escapeHtml(order.customer_name)}</strong></div>
        <div><span>Email</span><strong>${escapeHtml(order.customer_email)}</strong></div>
        <div><span>Trạng thái</span><strong>${statusLabel(order.status)}</strong></div>
      </div>
      <div class="detail-meta">
        <div><span>Tổng tiền</span><strong>${escapeHtml(money(order.total_amount))}</strong></div>
        <div><span>Ngày tạo</span><strong>${escapeHtml(dateTime(order.created_at))}</strong></div>
        <div><span>Số mặt hàng</span><strong>${items.length}</strong></div>
      </div>
      <h3 class="detail-items-title">Sản phẩm trong đơn</h3>
      <div class="table-wrap"><table>
        <thead><tr><th>Sản phẩm</th><th>Số lượng</th><th>Đơn giá</th><th>Thành tiền</th>${isPending ? "<th></th>" : ""}</tr></thead>
        <tbody>${items.length ? items.map((item) => `<tr>
          <td>${escapeHtml(item.product_name)}<span class="table-secondary">Mã SP-${escapeHtml(item.product_id)}</span></td>
          <td>${escapeHtml(item.quantity)}</td>
          <td>${escapeHtml(money(item.unit_price))}</td>
          <td>${escapeHtml(money(item.total_price))}</td>
          ${isPending ? `<td><div class="row-actions">
            <button class="row-button" type="button" data-action="edit-item" data-id="${escapeHtml(item.id)}">Sửa</button>
            ${state.role === "admin" ? `<button class="row-button row-button-danger" type="button" data-action="delete-item" data-id="${escapeHtml(item.id)}">Xóa</button>` : ""}
          </div></td>` : ""}
        </tr>`).join("") : `<tr><td colspan="${isPending ? 5 : 4}" class="empty-state">Đơn chưa có sản phẩm.</td></tr>`}</tbody>
      </table></div>
      ${isPending ? "" : `<p class="detail-note">Chi tiết đơn chỉ có thể sửa khi đơn đang chờ xử lý.</p>`}`;
    const detailDialog = byId("orderDetailDialog");
    if (!detailDialog.open) detailDialog.showModal();
  }

  function openItemEditor(id) {
    const item = state.orderItems.find((row) => Number(row.id) === Number(id));
    if (!item) {
      toast("Không tìm thấy chi tiết đơn hàng.", "error");
      return;
    }
    state.editingOrderId = Number(item.order_id);
    byId("itemId").value = item.id;
    byId("itemQuantity").value = item.quantity;
    showFormError("itemFormError", "");
    byId("itemDialog").showModal();
  }

  async function saveItem(event) {
    event.preventDefault();
    const id = byId("itemId").value;
    const quantity = Number(byId("itemQuantity").value);
    const submit = event.submitter;
    submit.disabled = true;
    try {
      await api(API.orders, `/order_items/${id}`, { method: "PUT", body: { quantity } });
      byId("itemDialog").close();
      await refreshAfterOrderChange();
      if (state.editingOrderId) openOrderDetails(state.editingOrderId);
      toast("Đã cập nhật số lượng và tồn kho.");
    } catch (error) {
      showFormError("itemFormError", errorMessage(error));
    } finally {
      submit.disabled = false;
    }
  }

  async function deleteOrderItem(id) {
    if (!window.confirm("Xóa sản phẩm khỏi đơn và hoàn lại tồn kho?")) return;
    const item = state.orderItems.find((row) => Number(row.id) === Number(id));
    try {
      await api(API.orders, `/order_items/${id}`, { method: "DELETE" });
      await refreshAfterOrderChange();
      if (item) openOrderDetails(item.order_id);
      toast("Đã xóa mặt hàng và hoàn lại tồn kho.");
    } catch (error) {
      toast(errorMessage(error), "error");
    }
  }

  async function generateReport(orderId) {
    try {
      await Promise.all([loadOrders(), loadReports()]);
      const order = state.orders.find((item) => Number(item.id) === Number(orderId));
      if (!order || order.status !== "completed") {
        throw new Error("Chỉ có thể lập báo cáo cho đơn đã hoàn thành.");
      }
      const items = state.orderItems.filter((item) => Number(item.order_id) === Number(orderId));
      if (!items.length) throw new Error("Đơn hàng chưa có sản phẩm để lập báo cáo.");

      let report = reportForOrder(orderId);
      if (!report) {
        report = await api(API.reports, "/reports/orders", {
          method: "POST",
          body: { order_id: Number(orderId) }
        });
      }
      if (!report || !report.id) throw new Error("ReportingService không trả về mã báo cáo đơn.");

      const grouped = new Map();
      items.forEach((item) => {
        const productId = Number(item.product_id);
        const current = grouped.get(productId) || { product_id: productId, total_sold: 0, revenue: 0, cost: 0 };
        current.total_sold += Number(item.quantity);
        current.revenue += Number(item.unit_price) * Number(item.quantity);
        current.cost += Number(item.unit_cost) * Number(item.quantity);
        grouped.set(productId, current);
      });

      const existingIds = new Set(state.productReports
        .filter((item) => Number(item.order_report_id) === Number(report.id))
        .map((item) => Number(item.product_id)));
      const products = [...grouped.values()].filter((item) => !existingIds.has(item.product_id));
      if (products.length) {
        await api(API.reports, "/reports/products", {
          method: "POST",
          body: { order_report_id: Number(report.id), products }
        });
      }
      await Promise.all([loadReports(), loadOrders()]);
      renderDashboard();
      toast(products.length ? `Đã lập báo cáo cho đơn #${orderId}.` : `Báo cáo đơn #${orderId} đã đầy đủ.`);
    } catch (error) {
      toast(`Không thể lập báo cáo: ${errorMessage(error)}`, "error");
    }
  }

  async function deleteReport(type, id) {
    const label = type === "orders" ? "báo cáo đơn hàng" : "báo cáo sản phẩm";
    if (!window.confirm(`Xóa ${label} #${id}?`)) return;
    try {
      await api(API.reports, `/reports/${type}/${id}`, { method: "DELETE" });
      await loadReports();
      toast(`Đã xóa ${label} #${id}.`);
    } catch (error) {
      toast(errorMessage(error), "error");
    }
  }

  async function handleProductAction(event) {
    const button = event.target.closest("[data-action]");
    if (!button) return;
    const id = Number(button.dataset.id);
    if (button.dataset.action === "edit-product") {
      try {
        openProductDialog(await api(API.products, `/products/${id}`));
      } catch (error) {
        toast(errorMessage(error), "error");
      }
    }
    if (button.dataset.action === "delete-product") {
      if (!window.confirm(`Xóa sản phẩm #${id}?`)) return;
      try {
        await api(API.products, `/products/${id}`, { method: "DELETE" });
        await loadProducts();
        renderDashboard();
        toast(`Đã xóa sản phẩm #${id}.`);
      } catch (error) {
        toast(errorMessage(error), "error");
      }
    }
  }

  async function handleOrderAction(event) {
    const button = event.target.closest("[data-action]");
    if (!button) return;
    const id = Number(button.dataset.id);
    if (button.dataset.action === "view-order") openOrderDetails(id);
    if (button.dataset.action === "complete-order") await updateOrderStatus(id, "completed");
    if (button.dataset.action === "cancel-order") await updateOrderStatus(id, "cancelled");
    if (button.dataset.action === "delete-order") await deleteOrder(id);
    if (button.dataset.action === "view-report") await generateReport(id);
  }

  async function handleReportAction(event) {
    const button = event.target.closest("[data-action]");
    if (!button) return;
    const type = button.dataset.action === "delete-order-report" ? "orders" : "products";
    await deleteReport(type, Number(button.dataset.id));
  }

  async function handleUserAction(event) {
    const button = event.target.closest("[data-action='save-role']");
    if (!button) return;
    const id = Number(button.dataset.id);
    const select = byId("usersBody").querySelector(`[data-user-role="${id}"]`);
    const user = state.users.find((item) => Number(item.id) === id);
    if (!select || !user) return;
    if (user.role === select.value) {
      toast("Vai trò không thay đổi.");
      return;
    }

    button.disabled = true;
    try {
      await api(API.auth, `/users/${id}/role`, {
        method: "PUT",
        body: { role: select.value }
      });
      await loadUsers();
      toast(`Đã cập nhật quyền cho ${user.username}. Tài khoản đó cần đăng nhập lại.`);
    } catch (error) {
      toast(errorMessage(error), "error");
    } finally {
      button.disabled = false;
    }
  }

  async function login(event) {
    event.preventDefault();
    showLoginError("");
    const submit = event.submitter;
    submit.disabled = true;
    try {
      const result = await api(API.auth, "/auth/login", {
        method: "POST",
        auth: false,
        body: {
          username: byId("loginUsername").value.trim(),
          password: byId("loginPassword").value
        }
      });
      if (!result || !result.token) throw new Error("AuthService không trả về token.");
      state.token = result.token;
      localStorage.setItem(TOKEN_KEY, state.token);
      const identity = await api(API.auth, "/auth");
      if (!identity || !identity.username || !["admin", "staff"].includes(identity.role)) {
        throw new Error("AuthService không trả về thông tin vai trò hợp lệ.");
      }
      state.username = identity.username;
      state.role = identity.role;
      showWorkspace();
      switchPage("overview");
      await loadAll();
    } catch (error) {
      state.token = "";
      localStorage.removeItem(TOKEN_KEY);
      showLoginError(errorMessage(error));
    } finally {
      submit.disabled = false;
    }
  }

  async function boot() {
    if (!state.token) return;
    try {
      const identity = await api(API.auth, "/auth");
      if (!identity || !identity.username || !["admin", "staff"].includes(identity.role)) {
        throw new Error("Phiên đăng nhập thiếu vai trò hợp lệ.");
      }
      state.username = identity.username;
      state.role = identity.role;
      showWorkspace();
      await loadAll();
    } catch (error) {
      state.token = "";
      localStorage.removeItem(TOKEN_KEY);
      showLogin(error.status === 401 ? "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại." : errorMessage(error));
    }
  }

  document.querySelectorAll("[data-page-link]").forEach((button) => {
    button.addEventListener("click", (event) => {
      event.preventDefault();
      switchPage(button.dataset.pageLink);
    });
  });
  document.querySelectorAll("[data-close-dialog]").forEach((button) => {
    button.addEventListener("click", () => byId(button.dataset.closeDialog).close());
  });
  byId("loginForm").addEventListener("submit", login);
  byId("logoutButton").addEventListener("click", () => {
    state.token = "";
    state.username = "";
    state.role = "";
    localStorage.removeItem(TOKEN_KEY);
    showLogin();
  });
  byId("refreshButton").addEventListener("click", async (event) => {
    const button = event.currentTarget;
    button.disabled = true;
    try {
      const refreshed = await loadAll();
      if (state.page === "users" && state.role === "admin") await loadUsers();
      if (refreshed) toast("Dữ liệu đã được làm mới.");
    } finally {
      button.disabled = false;
    }
  });
  byId("productSearch").addEventListener("input", renderProducts);
  byId("orderStatusFilter").addEventListener("change", renderOrders);
  byId("addProductButton").addEventListener("click", () => openProductDialog());
  byId("productForm").addEventListener("submit", saveProduct);
  byId("productsBody").addEventListener("click", handleProductAction);
  byId("createOrderButton").addEventListener("click", () => {
    state.cart = [];
    byId("orderForm").reset();
    showFormError("orderFormError", "");
    renderProductOptions();
    renderCart();
    byId("orderDialog").showModal();
  });
  byId("addCartItemButton").addEventListener("click", addCartItem);
  byId("cartItems").addEventListener("click", (event) => {
    const button = event.target.closest("[data-action='remove-cart-item']");
    if (!button) return;
    state.cart = state.cart.filter((item) => Number(item.product_id) !== Number(button.dataset.id));
    renderCart();
  });
  byId("orderForm").addEventListener("submit", submitOrder);
  byId("ordersBody").addEventListener("click", handleOrderAction);
  byId("orderDetailContent").addEventListener("click", (event) => {
    const button = event.target.closest("[data-action]");
    if (!button) return;
    if (button.dataset.action === "edit-item") openItemEditor(Number(button.dataset.id));
    if (button.dataset.action === "delete-item") deleteOrderItem(Number(button.dataset.id));
  });
  byId("itemForm").addEventListener("submit", saveItem);
  byId("generateReportButton").addEventListener("click", () => {
    const orderId = Number(byId("reportOrderSelect").value);
    if (orderId) generateReport(orderId);
  });
  byId("orderReportsBody").addEventListener("click", handleReportAction);
  byId("productReportsBody").addEventListener("click", handleReportAction);
  byId("usersBody").addEventListener("click", handleUserAction);

  boot();
})();
