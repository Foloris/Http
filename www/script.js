// HTTP服务器测试页面的JavaScript代码

console.log('HTTP服务器测试页面已加载');

// 页面加载完成后的初始化
document.addEventListener('DOMContentLoaded', function() {
    console.log('DOM加载完成');

    // 注册表单提交处理
    const registerForm = document.getElementById('register-form');
    if (registerForm) {
        registerForm.addEventListener('submit', function(e) {
            e.preventDefault();
            handleFormSubmit(this, '/register', 'register-message');
        });
    }

    // 登录表单提交处理
    const loginForm = document.getElementById('login-form');
    if (loginForm) {
        loginForm.addEventListener('submit', function(e) {
            e.preventDefault();
            handleFormSubmit(this, '/login', 'login-message');
        });
    }

    // 测试所有链接
    testAllLinks();
});

// 处理表单提交
function handleFormSubmit(form, url, messageId) {
    const formData = new FormData(form);
    const data = new URLSearchParams(formData).toString();

    console.log('提交表单到:', url, '数据:', data);

    fetch(url, {
        method: 'POST',
        headers: {
            'Content-Type': 'application/x-www-form-urlencoded',
        },
        body: data
    })
        .then(response => {
            console.log('响应状态:', response.status);
            return response.text();
        })
        .then(html => {
            // 显示响应结果
            showMessage(messageId, html);
        })
        .catch(error => {
            console.error('请求失败:', error);
            showMessage(messageId, '请求失败: ' + error.message, 'error');
        });
}

// 显示消息
function showMessage(elementId, content, type = 'success') {
    let messageDiv = document.getElementById(elementId);

    if (!messageDiv) {
        messageDiv = document.createElement('div');
        messageDiv.id = elementId;
        messageDiv.className = 'message ' + type;
        document.querySelector('.api-test').appendChild(messageDiv);
    }

    messageDiv.className = 'message ' + type;
    messageDiv.innerHTML = content;
    messageDiv.style.display = 'block';

    // 5秒后自动隐藏
    setTimeout(() => {
        messageDiv.style.display = 'none';
    }, 5000);
}

// 测试所有链接
function testAllLinks() {
    const links = document.querySelectorAll('a[href^="/"]');
    links.forEach(link => {
        link.addEventListener('click', function(e) {
            console.log('点击链接:', this.href);
            // 可以在这里添加链接点击的跟踪或其他处理
        });
    });
}

// 添加一个简单的测试函数
function testGETRequest(url) {
    return fetch(url)
        .then(response => {
            return {
                status: response.status,
                ok: response.ok,
                contentType: response.headers.get('Content-Type')
            };
        });
}

// 页面功能测试
function runPageTests() {
    console.log('运行页面功能测试...');

    // 测试本地链接
    const testUrls = ['/', '/style.css', '/script.js', '/test.txt'];

    testUrls.forEach(url => {
        testGETRequest(url).then(result => {
            console.log(`测试 ${url}:`, result);
        });
    });
}

// 如果有控制台，添加一个全局函数用于手动测试
if (typeof window !== 'undefined') {
    window.testServer = {
        testGET: testGETRequest,
        runTests: runPageTests
    };
}