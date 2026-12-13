from kivy.app import App
from kivy.uix.button import Button
from kivy.uix.boxlayout import BoxLayout
import subprocess

class MainApp(App):
    def build(self):
        layout = BoxLayout(orientation='vertical', padding=50, spacing=20)
        self.btn = Button(text="Test Root", font_size=30)
        self.btn.bind(on_press=self.test_root)
        layout.add_widget(self.btn)
        return layout

    def test_root(self, instance):
        self.btn.text = "Testing..."
        try:
            result = subprocess.run(["su", "-c", "echo 'Root OK!'"], capture_output=True, text=True, timeout=5)
            if result.stdout:
                self.btn.text = "Root Success!"
            else:
                self.btn.text = "Root Denied"
        except Exception as e:
            self.btn.text = f"Error: {str(e)}"

if __name__ == '__main__':
    MainApp().run()