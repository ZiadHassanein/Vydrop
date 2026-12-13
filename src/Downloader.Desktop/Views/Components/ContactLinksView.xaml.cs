using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Data;

namespace YouTubeDownloader;

public partial class ContactLinksView : UserControl
{
    public ContactLinksView()
    {
        InitializeComponent();
        AddChoices(GitHubContact, "https://github.com/", "github", "github-heba");
        AddChoices(LinkedInContact, "https://www.linkedin.com/", "linkedin", "linkedin-heba");
        AddChoices(EmailContact, "mailto:", "email", "email-heba");
    }

    private void AddChoices(Button button, string prefix, params string[] destinations)
    {
        var menu = new ContextMenu
        {
            Style = (Style)FindResource("OutputFormatMenu"),
            Placement = PlacementMode.Top,
            PlacementTarget = button,
            FlowDirection = FlowDirection.LeftToRight,
            FontSize = 14
        };
        menu.SetBinding(DataContextProperty, new Binding(nameof(DataContext)) { Source = button });
        foreach (string destination in destinations)
        {
            var item = new MenuItem
            {
                Header = DesktopActions.ContactUrl(destination)[prefix.Length..].TrimEnd('/'),
                Style = (Style)FindResource("SelectionMenuItem"),
                CommandParameter = destination
            };
            item.SetBinding(MenuItem.CommandProperty, new Binding(nameof(MainViewModel.SocialCommand)));
            menu.Items.Add(item);
        }
        button.ContextMenu = menu;
        button.Click += (_, _) => menu.IsOpen = true;
    }
}
